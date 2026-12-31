package io.github.mario2712.dropcrate.data.backup

import android.content.Context
import android.os.Environment
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import io.github.mario2712.dropcrate.BuildConfig
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FolderSortPrefEntity
import io.github.mario2712.dropcrate.data.db.PlayEventEntity
import io.github.mario2712.dropcrate.data.db.PlaylistEntity
import io.github.mario2712.dropcrate.data.db.PlaylistEntryEntity
import io.github.mario2712.dropcrate.data.db.QueueEntity
import io.github.mario2712.dropcrate.data.db.QueueEntryEntity
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.db.RepeatMode
import io.github.mario2712.dropcrate.data.db.SplitExceptionEntity
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.network.NetworkPolicy
import io.github.mario2712.dropcrate.data.network.NetworkSettings
import io.github.mario2712.dropcrate.data.network.SourceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private val Context.backupDataStore by preferencesDataStore(name = "backup_settings")

/** Ergebnis eines Imports (BAK-05). */
data class ImportReport(
    val settingsApplied: Boolean = false,
    val states: Int = 0,
    val playlistsCreated: Int = 0,
    val playlistsUpdated: Int = 0,
    val queues: Int = 0,
    val events: Int = 0,
    /** Songs der Sicherung, die hier nicht gefunden wurden (z. B. Datei fehlt) – werden übersprungen. */
    val unmatched: Int = 0,
    val unmatchedExamples: List<String> = emptyList(),
    val safetyBackup: String? = null,
)

/**
 * Export, Import und automatische Sicherung (Kap. 2.15). Dropbox-Zugangsdaten werden nie exportiert (BAK-07),
 * ebenso keine gerätespezifischen Pfade (Musikordner).
 */
class BackupRepository(
    private val context: Context,
    private val db: DropcrateDatabase,
    private val library: LibrarySettings,
    private val network: NetworkSettings,
    private val covers: io.github.mario2712.dropcrate.data.library.CoverStore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.backupDao()
    private val autoKey = booleanPreferencesKey("auto_backup")
    private val lastHashKey = stringPreferencesKey("last_hash")
    private val lastAtKey = longPreferencesKey("last_at")

    val autoBackupEnabled: Flow<Boolean> = context.backupDataStore.data.map { it[autoKey] ?: true }
    val lastAutoBackup: Flow<Long?> = context.backupDataStore.data.map { it[lastAtKey] }
    suspend fun setAutoBackup(enabled: Boolean) { context.backupDataStore.edit { it[autoKey] = enabled } }

    // ---------- Erstellen ----------

    suspend fun create(areas: Set<BackupArea>): BackupData = withContext(Dispatchers.IO) {
        val states = if (BackupArea.SONGS in areas) {
            dao.states().filter { it.favorite || it.playCount > 0 || it.skipCount > 0 || it.lastPlayed != null }.map {
                StateB(it.songId, it.favorite, it.favoritedAt, it.playCount, it.skipCount, it.lastPlayed)
            }
        } else emptyList()
        val playlists = if (BackupArea.PLAYLISTS in areas) {
            val entries = dao.playlistEntries().groupBy { it.playlistId }
            dao.playlists().map { p -> PlaylistB(p.name, p.created, p.updated, entries[p.playlistId].orEmpty().map { it.songId }) }
        } else emptyList()
        val queues = if (BackupArea.QUEUES in areas) {
            val entries = dao.queueEntries().groupBy { it.queueId }
            dao.queues().map { q ->
                QueueB(q.name, q.sourceType.name, q.sourceRef, q.positionIndex, q.positionMs, q.shuffle, q.repeatMode.name, q.lastPlayedAt, q.orderIdx,
                    entries[q.queueId].orEmpty().map { QueueEntryB(it.songId, it.originalPosition) })
            }
        } else emptyList()
        val history = if (BackupArea.HISTORY in areas) {
            dao.events().map { EventB(it.songId, it.startedAt, it.listenedMs, it.counted, it.skipped) }
        } else emptyList()
        // Identitäten aller referenzierten Songs
        val referenced = HashSet<String>().apply {
            states.forEach { add(it.songId) }
            playlists.forEach { addAll(it.songIds) }
            queues.forEach { q -> q.entries.forEach { add(it.songId) } }
            history.forEach { add(it.songId) }
        }
        val paths = dao.songPaths().groupBy({ it.songId }, { it.relativePath })
        val songs = dao.songIdentities().filter { it.songId in referenced }.map {
            SongRef(it.songId, it.dropcrateId, it.audioFingerprint, it.metadataKey, paths[it.songId].orEmpty().distinct(), it.title, it.artistDisplay)
        }
        BackupData(
            manifest = BackupManifest(BackupCodec.SCHEMA_VERSION, BuildConfig.VERSION_NAME, if (BuildConfig.IS_DEBUG_VARIANT) "debug" else "release", clock(), areas),
            settings = if (BackupArea.SETTINGS in areas) exportSettings() else emptyMap(),
            albumInfos = if (BackupArea.SETTINGS in areas) db.indexDao().albumInfos().map { a ->
                val cover = a.coverKey?.let { covers?.fileFor(it) }?.takeIf { it.isFile }?.readBytes()
                AlbumInfoB(a.title, a.albumArtist, a.year, cover?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }, a.area)
            } else emptyList(),
            songs = songs, states = states, playlists = playlists, queues = queues, history = history,
        )
    }

    /** Schreibt die Sicherung als ZIP. [out] bleibt offen (der Aufrufer schließt bzw. synchronisiert ihn). */
    fun writeZip(data: BackupData, out: OutputStream) {
        val zip = ZipOutputStream(out)
        BackupCodec.encode(data).forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /** Liest eine Sicherung (nur bekannte Dateien, mit Größenlimit). */
    fun readZip(input: InputStream): BackupData {
        val files = mutableMapOf<String, String>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name !in KNOWN_FILES) continue
                val bytes = zip.readBytesLimited(MAX_ENTRY_BYTES)
                files[entry.name] = bytes.toString(Charsets.UTF_8)
            }
        }
        return BackupCodec.decode(files)
    }

    fun suggestedFileName(): String = "dropcrate-backup-" + SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ROOT).format(Date(clock())) + ".zip"

    // ---------- Einstellungen ----------

    private suspend fun exportSettings(): Map<String, String> = buildMap {
        put("lib.separators", LibrarySettings.encode(library.separators.first()))
        put("lib.maxQueues", library.maxQueues.first().toString())
        put("lib.queueCleanupDays", library.queueCleanupDays.first().toString())
        put("lib.onlineSearch", library.onlineSearchEnabled.first().toString())
        put("lib.jumpToNowPlaying", library.jumpToNowPlaying.first().toString())
        put("lib.cacheMb", library.cacheSizeMb.first().toString())
        put("lib.prefetch", library.prefetchCount.first().toString())
        put("lib.compilationNames", LibrarySettings.encode(library.compilationNames.first()))
        put("lib.hideGuestOnlyArtists", library.hideGuestOnlyArtists.first().toString())
        put("lib.singlesPrefixes", LibrarySettings.encode(library.singlesPrefixes.first()))
        put("lib.albumInMediaControls", library.albumInMediaControls.first().toString())
        put("net.policy", network.policy.first().encode())
        put("net.sourceMode", network.sourceMode.first().name)
        put("net.hideUnavailable", network.hideUnavailable.first().toString())
        put("splitExceptions", LibrarySettings.encode(dao.splitExceptions()))
        dao.folderSorts().forEach { put("folderSort." + it.relativePath, it.sortMode) }
    }

    private suspend fun importSettings(s: Map<String, String>, mode: ImportMode) {
        s["lib.separators"]?.let { library.setSeparators(LibrarySettings.decode(it)) }
        s["lib.maxQueues"]?.toIntOrNull()?.let { library.setMaxQueues(it) }
        s["lib.queueCleanupDays"]?.toIntOrNull()?.let { library.setQueueCleanupDays(it) }
        s["lib.onlineSearch"]?.toBooleanStrictOrNull()?.let { library.setOnlineSearchEnabled(it) }
        s["lib.jumpToNowPlaying"]?.toBooleanStrictOrNull()?.let { library.setJumpToNowPlaying(it) }
        s["lib.cacheMb"]?.toIntOrNull()?.let { library.setCacheSizeMb(it) }
        s["lib.prefetch"]?.toIntOrNull()?.let { library.setPrefetchCount(it) }
        s["lib.compilationNames"]?.let { library.setCompilationNames(LibrarySettings.decode(it)) }
        s["lib.hideGuestOnlyArtists"]?.toBooleanStrictOrNull()?.let { library.setHideGuestOnlyArtists(it) }
        s["lib.singlesPrefixes"]?.let { library.setSinglesPrefixes(LibrarySettings.decode(it)) }
        s["lib.albumInMediaControls"]?.toBooleanStrictOrNull()?.let { library.setAlbumInMediaControls(it) }
        s["net.policy"]?.let { network.setPolicy(NetworkPolicy.decode(it)) }
        s["net.sourceMode"]?.let { v -> SourceMode.entries.firstOrNull { it.name == v } }?.let { network.setSourceMode(it) }
        s["net.hideUnavailable"]?.toBooleanStrictOrNull()?.let { network.setHideUnavailable(it) }
        s["splitExceptions"]?.let { v ->
            if (mode == ImportMode.REPLACE) dao.clearSplitExceptions()
            dao.insertSplitExceptions(LibrarySettings.decode(v).map(::SplitExceptionEntity))
        }
        val sorts = s.filterKeys { it.startsWith("folderSort.") }.map { (k, v) -> FolderSortPrefEntity(k.removePrefix("folderSort."), v) }
        if (sorts.isNotEmpty()) dao.upsertFolderSorts(sorts)
    }

    // ---------- Import ----------

    suspend fun import(data: BackupData, areas: Set<BackupArea>, mode: ImportMode): ImportReport = withContext(Dispatchers.IO) {
        // BAK-09: vor dem Ersetzen den aktuellen Stand sichern
        val safety = if (mode == ImportMode.REPLACE) runCatching { writeLocalBackup(prefix = "vor-import") }.getOrNull()?.name else null

        val wanted = areas intersect data.manifest.areas
        val paths = dao.songPaths().groupBy({ it.songId }, { it.relativePath })
        val matcher = SongMatcher(dao.songIdentities().map { LocalSong(it.songId, it.dropcrateId, it.audioFingerprint, it.metadataKey, paths[it.songId].orEmpty()) })
        val refs = data.songs.associateBy { it.id }
        val mapping = HashMap<String, String?>()
        val unmatched = linkedSetOf<String>()
        fun local(backupId: String): String? = mapping.getOrPut(backupId) {
            val ref = refs[backupId] ?: SongRef(backupId, null, null, null, emptyList(), null, null)
            matcher.match(ref).also { if (it == null) unmatched += backupId }
        }

        var report = ImportReport(safetyBackup = safety)
        if (BackupArea.SETTINGS in wanted && data.albumInfos.isNotEmpty()) {
            val idx = db.indexDao()
            for (a in data.albumInfos) {
                if (mode == ImportMode.MERGE && idx.albumInfo(a.title, a.albumArtist) != null) continue
                val key = a.coverBase64?.let { runCatching { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }.getOrNull() }?.let { covers?.save(it) }
                idx.upsertAlbumInfo(io.github.mario2712.dropcrate.data.db.AlbumInfoEntity(a.title, a.albumArtist, a.year, key, a.area))
            }
        }
        if (BackupArea.SETTINGS in wanted && data.settings.isNotEmpty()) {
            importSettings(data.settings, mode)
            report = report.copy(settingsApplied = true)
        }
        db.withTransaction {
            if (BackupArea.SONGS in wanted) {
                val existing = dao.states().associateBy { it.songId }
                val merged = data.states.mapNotNull { st ->
                    val id = local(st.songId) ?: return@mapNotNull null
                    val cur = existing[id]?.let { StateB(it.songId, it.favorite, it.favoritedAt, it.playCount, it.skipCount, it.lastPlayed) }
                    val m = BackupMerge.state(cur, st.copy(songId = id), mode)
                    (existing[id] ?: UserSongStateEntity(id)).copy(
                        favorite = m.favorite, favoritedAt = m.favoritedAt, playCount = m.playCount, skipCount = m.skipCount, lastPlayed = m.lastPlayed,
                    )
                }.associateBy { it.songId }.values.toList()
                dao.upsertStates(merged)
                report = report.copy(states = merged.size)
            }
            if (BackupArea.PLAYLISTS in wanted) {
                val pdao = db.playlistDao()
                var created = 0
                var updated = 0
                for (p in data.playlists) {
                    val ids = p.songIds.mapNotNull(::local)
                    val existing = pdao.playlistByName(p.name)
                    if (existing == null) {
                        val id = pdao.insert(PlaylistEntity(name = p.name, created = p.created.takeIf { it > 0 } ?: clock(), updated = clock()))
                        pdao.insertEntries(ids.mapIndexed { i, s -> PlaylistEntryEntity(id, i, s) })
                        created++
                    } else {
                        val current = pdao.entries(existing.playlistId).map { it.songId }
                        val result = BackupMerge.playlist(current, ids, mode)
                        if (result != current) {
                            pdao.clearEntries(existing.playlistId)
                            pdao.insertEntries(result.mapIndexed { i, s -> PlaylistEntryEntity(existing.playlistId, i, s) })
                            pdao.update(existing.copy(updated = clock()))
                            updated++
                        }
                    }
                }
                report = report.copy(playlistsCreated = created, playlistsUpdated = updated)
            }
            if (BackupArea.QUEUES in wanted) {
                val qdao = db.queueDao()
                if (mode == ImportMode.REPLACE) dao.deleteAllQueues()
                val names = dao.queues().map { it.name.lowercase() }.toHashSet()
                var order = (dao.queues().maxOfOrNull { it.orderIdx } ?: -1) + 1
                var count = 0
                for (q in data.queues.sortedBy { it.orderIdx }) {
                    if (!names.add(q.name.lowercase())) continue
                    val entries = q.entries.mapNotNull { e -> local(e.songId)?.let { e.copy(songId = it) } }
                    if (entries.isEmpty()) continue
                    val id = qdao.insertQueue(
                        QueueEntity(
                            name = q.name,
                            sourceType = QueueSourceType.entries.firstOrNull { it.name == q.sourceType } ?: QueueSourceType.CUSTOM,
                            sourceRef = q.sourceRef,
                            positionIndex = q.positionIndex.coerceIn(0, entries.size - 1),
                            positionMs = if (entries.size == q.entries.size) q.positionMs else 0L,
                            shuffle = q.shuffle,
                            repeatMode = RepeatMode.entries.firstOrNull { it.name == q.repeat } ?: RepeatMode.OFF,
                            lastPlayedAt = q.lastPlayedAt,
                            orderIdx = order++,
                        ),
                    )
                    qdao.insertEntries(entries.mapIndexed { i, e -> QueueEntryEntity(id, i, e.songId, e.originalPosition) })
                    count++
                }
                report = report.copy(queues = count)
            }
            if (BackupArea.HISTORY in wanted) {
                val have = dao.events().map { it.songId + "@" + it.startedAt }.toHashSet()
                val events = data.history.mapNotNull { e ->
                    val id = local(e.songId) ?: return@mapNotNull null
                    if (!have.add(id + "@" + e.startedAt)) return@mapNotNull null
                    PlayEventEntity(songId = id, startedAt = e.startedAt, listenedMs = e.listenedMs, counted = e.counted, skipped = e.skipped)
                }
                events.chunked(500).forEach { dao.insertEvents(it) }
                report = report.copy(events = events.size)
            }
        }
        report.copy(
            unmatched = unmatched.size,
            unmatchedExamples = unmatched.take(5).map { id -> refs[id]?.let { r -> listOfNotNull(r.artist, r.title).joinToString(" – ").ifEmpty { r.paths.firstOrNull() } } ?: id }
                .filterNotNull(),
        )
    }

    // ---------- Automatische Sicherung (BAK-06) ----------

    /** Lokaler Sicherungsordner außerhalb des Musikordners. */
    fun backupDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        if (BuildConfig.IS_DEBUG_VARIANT) "DropcrateDebug/Backups" else "Dropcrate/Backups",
    )

    /** Wöchentliche Sicherung: nur wenn sich seit der letzten etwas geändert hat; die letzten [KEEP] bleiben. */
    suspend fun autoBackup(): File? = withContext(Dispatchers.IO) {
        val data = create(BackupArea.entries.toSet())
        val hash = contentHash(data)
        val last = context.backupDataStore.data.first()[lastHashKey]
        if (hash == last) return@withContext null
        val file = writeLocalBackup(prefix = "auto", data = data)
        context.backupDataStore.edit { it[lastHashKey] = hash; it[lastAtKey] = clock() }
        file
    }

    /** Schreibt eine vollständige Sicherung in den lokalen Sicherungsordner und räumt alte auf. */
    suspend fun writeLocalBackup(prefix: String = "manuell", data: BackupData? = null): File = withContext(Dispatchers.IO) {
        val content = data ?: create(BackupArea.entries.toSet())
        val dir = backupDir().apply { mkdirs() }
        val name = "dropcrate-backup-$prefix-" + SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.ROOT).format(Date(clock())) + ".zip"
        val tmp = File(dir, ".$name.tmp")
        tmp.outputStream().use { out -> writeZip(content, out); out.flush(); runCatching { out.fd.sync() } }
        val target = File(dir, name)
        if (!tmp.renameTo(target)) { tmp.delete(); throw java.io.IOException("Sicherung konnte nicht gespeichert werden") }
        rotate(dir)
        if (prefix != "auto") context.backupDataStore.edit { it[lastAtKey] = clock() }
        target
    }

    private fun rotate(dir: File) {
        dir.listFiles { f -> f.isFile && f.name.startsWith("dropcrate-backup-") && f.name.endsWith(".zip") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEEP)
            ?.forEach { it.delete() }
    }

    /** Prüfsumme über den Inhalt ohne Zeitstempel des Manifests (Änderungserkennung). */
    private fun contentHash(data: BackupData): String {
        val files = BackupCodec.encode(data.copy(manifest = data.manifest.copy(createdAt = 0, appVersion = "")))
        val md = MessageDigest.getInstance("SHA-1")
        files.toSortedMap().forEach { (k, v) -> md.update(k.toByteArray()); md.update(v.toByteArray()) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val KEEP = 8
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private val KNOWN_FILES = setOf(
            BackupCodec.MANIFEST, BackupCodec.SETTINGS, BackupCodec.SONGS, BackupCodec.PLAYLISTS, BackupCodec.QUEUES, BackupCodec.HISTORY,
            BackupCodec.ALBUM_INFOS,
        )
    }
}

private fun InputStream.readBytesLimited(limit: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > limit) throw BackupCodec.InvalidBackupException("Datei in der Sicherung zu groß")
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
