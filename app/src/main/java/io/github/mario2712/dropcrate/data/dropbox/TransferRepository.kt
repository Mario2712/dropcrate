package io.github.mario2712.dropcrate.data.dropbox

import io.github.mario2712.dropcrate.data.db.CacheState
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.FileStatus
import io.github.mario2712.dropcrate.data.db.SongFileEntity
import io.github.mario2712.dropcrate.data.db.TransferJobEntity
import io.github.mario2712.dropcrate.data.db.TransferState
import io.github.mario2712.dropcrate.data.db.TransferType
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import io.github.mario2712.dropcrate.playback.StreamingCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Verwaltet und verarbeitet Transfer-Aufträge (LIB-08/11/12). Nie wird ein Song vollständig gelöscht (LIB-13):
 * „Nur in Dropbox behalten“ entfernt die lokale Kopie ausschließlich, wenn die Dropbox-Kopie nachweislich identisch ist.
 */
class TransferRepository(
    private val db: DropcrateDatabase,
    private val files: DropboxFiles,
    private val settings: LibrarySettings,
    private val scanner: LibraryScanner,
    private val network: NetworkMonitor,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.transferDao()
    private val index = db.indexDao()

    /** Wird vom Hintergrundauftrag gesetzt, um die Verarbeitung anzustoßen. */
    var starter: (() -> Unit)? = null

    fun observeCounts() = dao.observeCounts()
    fun observeLastError() = dao.observeLastError()
    suspend fun clearFinished() = dao.clearFinished()

    suspend fun enqueue(type: TransferType, songIds: List<String>): Int {
        val jobs = songIds.distinct().filter { dao.pendingCount(type, it) == 0 }.map { TransferJobEntity(type = type, songId = it, createdAt = clock()) }
        if (jobs.isNotEmpty()) dao.insert(jobs)
        starter?.invoke()
        return jobs.size
    }

    /** Verarbeitet alle offenen Aufträge, die das aktuelle Netz erlaubt. Liefert die Anzahl erledigter Aufträge. */
    suspend fun processAll(onProgress: (String) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        var done = 0
        var localChanged = false
        var dropboxChanged = false
        while (true) {
            val job = dao.nextPending() ?: break
            val perms = network.permissions.value
            val allowed = when (job.type) {
                TransferType.DOWNLOAD -> perms.canDownload
                TransferType.UPLOAD -> perms.canUpload
                TransferType.REMOVE_LOCAL -> true
            }
            if (!allowed) break // bleibt offen, bis das Netz es erlaubt
            onProgress(label(job.type))
            val result = runCatching { execute(job) }
            if (result.isSuccess) {
                dao.finish(job.id, TransferState.DONE, null)
                done++
                when (job.type) {
                    TransferType.DOWNLOAD, TransferType.REMOVE_LOCAL -> localChanged = true
                    TransferType.UPLOAD -> dropboxChanged = true
                }
            } else {
                dao.finish(job.id, TransferState.FAILED, result.exceptionOrNull()?.message ?: "Fehler")
            }
        }
        if (localChanged) scanner.scanLocal()?.join()
        if (dropboxChanged) dropboxSyncTrigger?.invoke()
        done
    }

    /** Wird gesetzt, um nach Uploads einen Dropbox-Sync anzustoßen. */
    var dropboxSyncTrigger: (() -> Unit)? = null

    private suspend fun execute(job: TransferJobEntity) {
        val localRoot = File(settings.currentLocalRoot())
        when (job.type) {
            TransferType.DOWNLOAD -> {
                val dbx = index.okFile(job.songId, FileSource.DROPBOX) ?: throw IOException("Keine Dropbox-Datei")
                if (index.okFile(job.songId, FileSource.LOCAL) != null) return // schon lokal
                files.download(dbx.dropboxId ?: throw IOException("Dropbox-ID fehlt"), dbx.size, dbx.contentHash, File(localRoot, dbx.relativePath))
            }
            TransferType.UPLOAD -> {
                val local = index.okFile(job.songId, FileSource.LOCAL) ?: throw IOException("Keine lokale Datei")
                if (index.okFile(job.songId, FileSource.DROPBOX) != null) return // schon in der Dropbox
                val root = settings.currentDropboxRoot()
                val file = File(localRoot, local.relativePath)
                val localHash = DropboxContentHash.of(file)
                val up = files.uploadNew(file, DropboxPaths.absolutePath(root, local.relativePath), root)
                if (up.contentHash != null && up.contentHash != localHash) throw IOException("Prüfsumme nach dem Hochladen stimmt nicht")
                registerUpload(local, up, root)
            }
            TransferType.REMOVE_LOCAL -> {
                val local = index.okFile(job.songId, FileSource.LOCAL) ?: return
                val dbxFiles = index.okFiles(job.songId, FileSource.DROPBOX)
                val dbx = (dbxFiles.firstOrNull { it.relativePath == local.relativePath } ?: dbxFiles.firstOrNull())
                    ?: throw IOException("Keine Dropbox-Kopie – lokale Datei bleibt erhalten")
                val hash = dbx.contentHash ?: throw IOException("Dropbox-Prüfsumme unbekannt – lokale Datei bleibt erhalten")
                val file = File(localRoot, local.relativePath)
                if (!file.isFile) return
                if (file.length() != dbx.size || DropboxContentHash.of(file) != hash) {
                    throw IOException("Lokale Datei unterscheidet sich von der Dropbox-Kopie – nicht gelöscht")
                }
                if (!file.delete()) throw IOException("Lokale Datei konnte nicht gelöscht werden")
                deleteEmptyParents(file.parentFile, localRoot)
            }
        }
    }

    /**
     * Trägt die hochgeladene Datei sofort als Dropbox-Kopie desselben Songs ein, damit z. B. „Nur in Dropbox behalten“
     * direkt möglich ist. Der nachfolgende Sync erkennt sie an der Revision als unverändert.
     */
    private suspend fun registerUpload(local: SongFileEntity, up: UploadedFile, root: String) {
        val rel = DropboxPaths.relativePath(DropboxPaths.normalizeRoot(root), up.pathLower, up.pathDisplay) ?: local.relativePath
        val existing = index.filesBySource(FileSource.DROPBOX).firstOrNull { it.relativePath == rel }
        val entry = local.copy(
            fileId = existing?.fileId ?: 0,
            source = FileSource.DROPBOX,
            relativePath = rel,
            dropboxId = up.id,
            rev = up.rev,
            contentHash = up.contentHash,
            size = up.size,
            mtime = up.serverModified,
            status = FileStatus.OK,
            lastSeen = clock(),
            cacheState = CacheState.NONE,
        )
        if (existing != null) index.updateFile(entry) else index.insertFile(entry)
    }

    private fun label(type: TransferType) = when (type) {
        TransferType.DOWNLOAD -> "Lade aufs Handy …"
        TransferType.UPLOAD -> "Lade in die Dropbox hoch …"
        TransferType.REMOVE_LOCAL -> "Entferne lokale Kopien …"
    }
}

/** Hält `song_file.cacheState` aktuell, damit „offline verfügbar“ in Listen und Abfragen genutzt werden kann (SRC-07). */
class CacheStateUpdater(private val db: DropcrateDatabase, private val streaming: StreamingCache) {
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val dao = db.indexDao()
        val rows = dao.filesBySource(FileSource.DROPBOX).filter { it.dropboxId != null }
        val complete = mutableListOf<Long>()
        val none = mutableListOf<Long>()
        for (r in rows) {
            val cached = streaming.isFullyCached(DropboxUris.create(r.dropboxId!!, r.rev), r.size)
            val target = if (cached) CacheState.COMPLETE else CacheState.NONE
            if (r.cacheState != target) (if (cached) complete else none) += r.fileId
        }
        complete.chunked(500).forEach { dao.setCacheState(it, CacheState.COMPLETE) }
        none.chunked(500).forEach { dao.setCacheState(it, CacheState.NONE) }
    }
}

/**
 * Entfernt nach dem Löschen einer Datei leer gewordene Ordner bis hinauf zum Musikordner (dieser bleibt immer).
 * `File.delete()` löscht Ordner nur, wenn sie wirklich leer sind – andere Dateien (Bilder, Playlists …) bleiben unangetastet.
 */
fun deleteEmptyParents(start: File?, root: File) {
    val rootPath = root.canonicalFile
    var dir = start?.canonicalFile
    while (dir != null && dir != rootPath && dir.path.startsWith(rootPath.path + File.separator)) {
        if (dir.list()?.isEmpty() != true || !dir.delete()) break
        dir = dir.parentFile
    }
}
