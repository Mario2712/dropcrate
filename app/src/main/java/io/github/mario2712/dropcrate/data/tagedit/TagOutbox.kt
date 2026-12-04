package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.db.CacheState
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.OutboxState
import io.github.mario2712.dropcrate.data.db.SongFileEntity
import io.github.mario2712.dropcrate.data.db.TagOutboxEntity
import io.github.mario2712.dropcrate.data.dropbox.ConflictException
import io.github.mario2712.dropcrate.data.dropbox.DropboxFiles
import io.github.mario2712.dropcrate.data.dropbox.DropboxPaths
import io.github.mario2712.dropcrate.data.dropbox.UploadedFile
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import io.github.mario2712.dropcrate.data.tags.CoverChange
import io.github.mario2712.dropcrate.data.tags.Mp3TagWriter
import io.github.mario2712.dropcrate.data.tags.TagChanges
import io.github.mario2712.dropcrate.data.tags.TagField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Reine Logik der Outbox (testbar): Kodierung und Zusammenführen von Änderungen. */
object OutboxModel {
    fun encodeFields(fields: Map<TagField, String>): String =
        JsonObject(fields.entries.sortedBy { it.key.name }.associate { (k, v) -> k.name to JsonPrimitive(v) }).toString()

    fun decodeFields(json: String): Map<TagField, String> = runCatching {
        Json.parseToJsonElement(json).jsonObject.mapNotNull { (k, v) ->
            val field = TagField.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            val value = v.jsonPrimitive.contentOrNull ?: return@mapNotNull null
            field to value
        }.toMap()
    }.getOrDefault(emptyMap())

    /**
     * Führt eine neue Änderung mit einem bestehenden (noch nicht hochgeladenen) Eintrag zusammen. Die ursprüngliche
     * Basis-Revision bleibt, neuere Feldwerte gewinnen; gibt es eine lokale Kopie, wird diese hochgeladen.
     */
    fun merge(existing: TagOutboxEntity?, new: TagOutboxEntity): TagOutboxEntity {
        if (existing == null) return new
        val fields = decodeFields(existing.fieldsJson) + decodeFields(new.fieldsJson)
        return new.copy(
            baseRev = existing.baseRev ?: new.baseRev,
            fromLocal = existing.fromLocal || new.fromLocal,
            fieldsJson = encodeFields(fields),
            cover = new.cover ?: existing.cover,
            overwrite = existing.overwrite && existing.state != OutboxState.CONFLICT,
            state = OutboxState.PENDING,
            error = null,
        )
    }
}

/**
 * Ausgang für Tag-Änderungen an Dropbox-Dateien (EDT-05/06/07). Änderungen werden auch offline gespeichert und
 * hochgeladen, sobald die Netzwerk-Matrix Uploads erlaubt. Hochgeladen wird nur mit der bekannten Revision –
 * hat sich die Dropbox-Datei inzwischen geändert, entsteht ein Konflikt, den der Benutzer auflöst.
 */
class TagOutbox(
    private val db: DropcrateDatabase,
    private val files: DropboxFiles,
    private val settings: LibrarySettings,
    private val network: NetworkMonitor,
    private val workDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.outboxDao()
    private val index = db.indexDao()

    /** Startet die Verarbeitung im Hintergrund (vom Worker gesetzt). */
    var starter: (() -> Unit)? = null

    /** Nach Uploads, deren Tags neu eingelesen werden müssen: Dropbox-Sync anstoßen. */
    var dropboxSyncTrigger: (() -> Unit)? = null

    fun observeCounts() = dao.observeCounts()
    fun observeRows() = dao.observeRows()

    /** Noch nicht hochgeladene Feldwerte eines Songs (für die Anzeige im Tag-Editor). */
    suspend fun pendingFields(songId: String): Map<TagField, String> =
        dao.get(songId)?.takeIf { !it.fromLocal }?.let { OutboxModel.decodeFields(it.fieldsJson) }.orEmpty()

    /**
     * Merkt eine Änderung für die Dropbox-Kopie eines Songs vor. [fromLocal] = lokale Kopie wurde bereits geändert
     * und wird hochgeladen; sonst werden [fields]/[cover] später auf die Dropbox-Datei angewendet.
     * Liefert false, wenn der Song keine Dropbox-Datei hat.
     */
    suspend fun enqueue(songId: String, fromLocal: Boolean, fields: Map<TagField, String>, cover: CoverChange?): Boolean {
        // Hat ein Song mehrere Dropbox-Dateien, die mit dem Pfad der lokalen Kopie nehmen
        val localPath = index.okFile(songId, FileSource.LOCAL)?.relativePath
        val candidates = index.okFiles(songId, FileSource.DROPBOX)
        val dbx = candidates.firstOrNull { it.relativePath == localPath } ?: candidates.firstOrNull() ?: return false
        val dropboxId = dbx.dropboxId ?: return false
        val coverMark = when (cover) {
            null -> null
            CoverChange.Remove -> "REMOVE"
            is CoverChange.Set -> { withContext(Dispatchers.IO) { coverFile(songId).apply { parentFile?.mkdirs() }.writeBytes(cover.data) }; "SET" }
        }
        val entry = TagOutboxEntity(
            songId = songId, dropboxId = dropboxId, relativePath = dbx.relativePath, baseRev = dbx.rev,
            fromLocal = fromLocal, fieldsJson = OutboxModel.encodeFields(if (fromLocal) emptyMap() else fields),
            cover = if (fromLocal) null else coverMark, overwrite = false, state = OutboxState.PENDING, error = null, updatedAt = clock(),
        )
        dao.upsert(OutboxModel.merge(dao.get(songId), entry))
        starter?.invoke()
        return true
    }

    /** Konflikt/Fehler: [keepMine] = eigene Änderung trotzdem hochladen, sonst verwerfen (Dropbox-Version bleibt). */
    suspend fun resolve(songId: String, keepMine: Boolean) {
        if (keepMine) {
            dao.retry(songId, overwrite = true)
            starter?.invoke()
        } else {
            discard(songId)
            dropboxSyncTrigger?.invoke()
        }
    }

    suspend fun retry(songId: String) {
        dao.retry(songId, overwrite = dao.get(songId)?.overwrite == true)
        starter?.invoke()
    }

    private suspend fun discard(songId: String) {
        dao.delete(songId)
        withContext(Dispatchers.IO) { coverFile(songId).delete() }
    }

    /** Lädt alle offenen Änderungen hoch, solange das Netz es erlaubt. Liefert die Anzahl erfolgreicher Uploads. */
    suspend fun processAll(onProgress: (String) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        var done = 0
        var needsSync = false
        while (network.permissions.value.canUpload) {
            val entry = dao.nextPending() ?: break
            onProgress("Lade Tag-Änderungen in die Dropbox …")
            try {
                needsSync = process(entry) || needsSync
                discard(entry.songId)
                done++
            } catch (e: ConflictException) {
                dao.setState(entry.songId, OutboxState.CONFLICT, e.message)
            } catch (e: Exception) {
                dao.setState(entry.songId, OutboxState.FAILED, e.message ?: e.javaClass.simpleName)
            }
        }
        if (needsSync) dropboxSyncTrigger?.invoke()
        done
    }

    /** Verarbeitet einen Eintrag. Liefert true, wenn die Tags per Sync neu eingelesen werden müssen. */
    private suspend fun process(entry: TagOutboxEntity): Boolean {
        // Genau die Datei, die beim Vormerken gemeint war (nicht irgendeine Dropbox-Datei des Songs)
        val dbx = index.fileByDropboxId(entry.dropboxId)?.takeIf { it.songId == entry.songId && it.status == io.github.mario2712.dropcrate.data.db.FileStatus.OK }
            ?: throw IOException("Dropbox-Datei nicht mehr vorhanden oder anders zugeordnet")
        val dropboxRoot = settings.currentDropboxRoot()
        val path = DropboxPaths.absolutePath(dropboxRoot, dbx.relativePath)
        if (entry.fromLocal) {
            val local = index.okFile(entry.songId, FileSource.LOCAL) ?: throw IOException("Lokale Datei nicht mehr vorhanden")
            val file = File(settings.currentLocalRoot(), local.relativePath).takeIf { it.isFile } ?: throw IOException("Lokale Datei fehlt")
            val up = files.uploadReplace(file, path, dropboxRoot, rev = if (entry.overwrite) null else entry.baseRev)
            register(dbx, up, fingerprint = local.audioFingerprint)
            return false
        }
        // Nur in der Dropbox: aktuelle Version holen, Tags lokal (in einer Arbeitskopie) schreiben, zurückladen.
        val tmp = File(workDir, "edit-" + sha1(entry.songId) + ".mp3")
        try {
            val meta = files.downloadLatest(entry.dropboxId, tmp)
            if (!entry.overwrite && entry.baseRev != null && meta.rev != entry.baseRev) throw ConflictException("Die Dropbox-Datei wurde inzwischen verändert")
            val cover = when (entry.cover) {
                "REMOVE" -> CoverChange.Remove
                "SET" -> coverFile(entry.songId).takeIf { it.isFile }?.let { CoverChange.Set(it.readBytes()) }
                else -> null
            }
            Mp3TagWriter.write(tmp, TagChanges(OutboxModel.decodeFields(entry.fieldsJson), cover, dropcrateId = entry.songId))
            val up = files.uploadReplace(tmp, path, dropboxRoot, rev = meta.rev)
            // Fingerabdruck leeren → der nächste Sync liest die neuen Tags ein (gleiche Datei, gleicher Song).
            register(dbx, up, fingerprint = null)
            return true
        } finally {
            tmp.delete()
        }
    }

    private suspend fun register(old: SongFileEntity, up: UploadedFile, fingerprint: String?) {
        index.updateFile(
            old.copy(rev = up.rev, contentHash = up.contentHash, size = up.size, mtime = up.serverModified,
                audioFingerprint = fingerprint, cacheState = CacheState.NONE, lastSeen = clock()),
        )
    }

    private fun coverFile(songId: String) = File(workDir, "cover-" + sha1(songId) + ".img")

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
