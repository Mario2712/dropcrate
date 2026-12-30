package io.github.mario2712.dropcrate.data.backup

import android.content.Context
import com.dropbox.core.v2.files.FileMetadata
import com.dropbox.core.v2.files.ListFolderErrorException
import io.github.mario2712.dropcrate.data.dropbox.DropboxAuth
import io.github.mario2712.dropcrate.data.dropbox.DropboxFiles
import io.github.mario2712.dropcrate.data.dropbox.DropboxPaths
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Eine Sicherung im Dropbox-Ordner. */
data class RemoteBackup(val name: String, val path: String, val size: Long, val modified: Long)

/**
 * Kopie der Sicherungen in der Dropbox (IDEA-20) unter `<Musikordner>/.dropcrate/Sicherungen/` – also nur
 * unterhalb des Musikordners (DBX-09). Hochgeladen wird die jeweils neueste lokale Sicherung, sobald das Netz
 * Uploads erlaubt; die letzten [KEEP] bleiben.
 */
class DropboxBackups(
    context: Context,
    private val auth: DropboxAuth,
    private val files: DropboxFiles,
    private val settings: LibrarySettings,
    private val network: NetworkMonitor,
    private val backups: BackupRepository,
) {
    private val prefs = context.getSharedPreferences("dropbox_backups", Context.MODE_PRIVATE)
    private val cacheDir = File(context.cacheDir, "restore")
    private val mutex = Mutex()
    private val _lastUploaded = MutableStateFlow(prefs.getString(KEY_LAST, null))
    /** Name der zuletzt hochgeladenen Sicherung. */
    val lastUploaded: StateFlow<String?> = _lastUploaded.asStateFlow()

    private suspend fun root() = settings.currentDropboxRoot()
    private suspend fun folder() = DropboxPaths.normalizeRoot(root()) + "/" + FOLDER

    /** Lädt die neueste lokale Sicherung hoch, falls noch nicht geschehen. Liefert ihren Namen oder null. */
    suspend fun uploadPending(): String? = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!auth.account.value.connected || !network.permissions.value.canUpload) return@withContext null
            val newest = backups.backupDir().listFiles { f -> f.isFile && f.name.startsWith("dropcrate-backup-") && f.name.endsWith(".zip") }
                ?.maxByOrNull { it.lastModified() } ?: return@withContext null
            if (newest.name == prefs.getString(KEY_LAST, null)) return@withContext null
            val root = root()
            files.uploadNew(newest, folder() + "/" + newest.name, root)
            prefs.edit().putString(KEY_LAST, newest.name).apply()
            _lastUploaded.value = newest.name
            runCatching { rotate(root) }
            newest.name
        }
    }

    /** Sicherungen in der Dropbox, neueste zuerst. */
    suspend fun list(): List<RemoteBackup> = withContext(Dispatchers.IO) {
        val client = auth.client() ?: return@withContext emptyList()
        val result = try {
            client.files().listFolder(folder())
        } catch (e: ListFolderErrorException) {
            return@withContext emptyList() // Ordner gibt es noch nicht
        }
        val entries = result.entries.toMutableList()
        var page = result
        while (page.hasMore) { page = client.files().listFolderContinue(page.cursor); entries += page.entries }
        entries.filterIsInstance<FileMetadata>().filter { it.name.endsWith(".zip") }
            .map { RemoteBackup(it.name, it.pathLower ?: (folder() + "/" + it.name), it.size, it.serverModified.time) }
            .sortedByDescending { it.modified }
    }

    /** Lädt eine Sicherung in den Cache (zum Import). */
    suspend fun download(backup: RemoteBackup): File = withContext(Dispatchers.IO) {
        val client = auth.client() ?: error("Dropbox nicht verbunden")
        cacheDir.mkdirs()
        cacheDir.listFiles()?.forEach { it.delete() }
        val target = File(cacheDir, backup.name)
        target.outputStream().use { out -> client.files().download(backup.path).download(out) }
        target
    }

    private suspend fun rotate(root: String) {
        val client = auth.client() ?: return
        list().drop(KEEP).forEach { b ->
            // Nur Sicherungen im eigenen Ordner unterhalb des Musikordners (DBX-09)
            if (DropboxPaths.isWriteAllowed(b.path, root) && b.path.contains("/$FOLDER/".lowercase())) client.files().deleteV2(b.path)
        }
    }

    companion object {
        const val FOLDER = ".dropcrate/Sicherungen"
        const val KEEP = 8
        private const val KEY_LAST = "last_uploaded"
    }
}
