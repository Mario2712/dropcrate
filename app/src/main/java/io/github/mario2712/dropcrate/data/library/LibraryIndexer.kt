package io.github.mario2712.dropcrate.data.library

import androidx.room.withTransaction
import io.github.mario2712.dropcrate.data.db.AlbumEntity
import io.github.mario2712.dropcrate.data.db.CacheState
import io.github.mario2712.dropcrate.data.db.CollectionEntity
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.FileStatus
import io.github.mario2712.dropcrate.data.db.GenreEntity
import io.github.mario2712.dropcrate.data.db.PersonEntity
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.SongAlbumExtraEntity
import io.github.mario2712.dropcrate.data.db.SongCollectionCrossRef
import io.github.mario2712.dropcrate.data.db.SongEntity
import io.github.mario2712.dropcrate.data.db.SongFileEntity
import io.github.mario2712.dropcrate.data.db.SongGenreCrossRef
import io.github.mario2712.dropcrate.data.db.SongPersonCrossRef
import io.github.mario2712.dropcrate.data.tags.ByteSource
import io.github.mario2712.dropcrate.data.tags.Mp3Analysis
import io.github.mario2712.dropcrate.data.tags.Mp3Analyzer
import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.UUID
import kotlin.math.abs

/** Eine beim Scan gefundene Datei (Pfad relativ zum Wurzelordner, mit "/" als Trenner). */
data class DiscoveredFile(
    val relativePath: String,
    val size: Long,
    val mtime: Long,
    /** Nur Dropbox: Datei-ID, Revision und Content-Hash. Eine geänderte Revision bedeutet geänderte Datei. */
    val dropboxId: String? = null,
    val rev: String? = null,
    val contentHash: String? = null,
)

data class IndexResult(
    val added: Int = 0,
    val updated: Int = 0,
    val unchanged: Int = 0,
    val missing: Int = 0,
    val moved: Int = 0,
    val failed: Int = 0,
    /** Die ersten Fehlermeldungen („Pfad: Grund“) für die Anzeige. */
    val errors: List<String> = emptyList(),
    /** Alle Dateien, die nicht gelesen werden konnten. */
    val failedPaths: List<String> = emptyList(),
) {
    val total: Int get() = added + updated + unchanged + failed
}

/**
 * Gleicht gefundene Dateien mit der Datenbank ab und pflegt die Song-Identität (Spezifikation Kap. 4):
 * - unveränderte Dateien werden nicht erneut gelesen,
 * - neue/geänderte Dateien werden analysiert und einem bestehenden oder neuen Song zugeordnet,
 * - verschwundene Dateien werden als MISSING markiert (Songs und Benutzerdaten bleiben erhalten),
 * - verschobene Dateien behalten ihren Song.
 */
class LibraryIndexer(
    private val db: DropcrateDatabase,
    private val coverStore: CoverStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val dao = db.indexDao()

    suspend fun indexSource(
        source: FileSource,
        discovered: List<DiscoveredFile>,
        splitter: MultiValueSplitter,
        open: (DiscoveredFile) -> ByteSource,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        /** Anzahl gleichzeitig analysierter Dateien (für Dropbox > 1, da jede Analyse auf Netzwerk wartet). */
        parallelism: Int = 1,
    ): IndexResult {
        val now = clock()
        val existing = dao.filesBySource(source).associateBy { it.relativePath }
        val seen = HashSet<Long>()
        val unchangedIds = mutableListOf<Long>()
        val restoredIds = mutableListOf<Long>()
        var added = 0
        var updated = 0
        var failed = 0
        val errors = mutableListOf<String>()
        val failedPaths = mutableListOf<String>()
        fun analyze(file: DiscoveredFile): Mp3Analysis? = try {
            open(file).use { Mp3Analyzer.analyze(it) }
        } catch (e: Exception) {
            synchronized(errors) { if (errors.size < 5) errors += "${file.relativePath}: ${e.message ?: e.javaClass.simpleName}" }
            null
        }

        var done = 0
        // Ohne Audio-Fingerabdruck war die letzte Analyse unvollständig → erneut analysieren.
        fun unchanged(ex: SongFileEntity, file: DiscoveredFile): Boolean =
            ex.songId != null && ex.audioFingerprint != null && ex.size == file.size &&
                (if (file.rev != null && ex.rev != null) ex.rev == file.rev else ex.mtime == file.mtime)

        val toAnalyze = mutableListOf<DiscoveredFile>()
        for (file in discovered) {
            val ex = existing[file.relativePath]
            if (ex != null && unchanged(ex, file)) {
                seen += ex.fileId
                unchangedIds += ex.fileId
                if (ex.status != FileStatus.OK) restoredIds += ex.fileId
                // Dropbox-Metadaten aktuell halten, ohne neu zu analysieren
                if (file.dropboxId != null && (ex.dropboxId != file.dropboxId || ex.rev != file.rev || ex.contentHash != file.contentHash)) {
                    dao.updateFile(ex.copy(dropboxId = file.dropboxId, rev = file.rev, contentHash = file.contentHash, mtime = file.mtime))
                }
                onProgress(++done, discovered.size)
            } else {
                toAnalyze += file
            }
        }

        // Analyse in Blöcken (parallel), Schreiben in die Datenbank sequenziell und in Originalreihenfolge.
        val chunkSize = maxOf(1, parallelism * 4)
        for (chunk in toAnalyze.chunked(chunkSize)) {
            val analyses: List<Mp3Analysis?> = if (parallelism <= 1) {
                chunk.map { file -> analyze(file) }
            } else {
                val gate = Semaphore(parallelism)
                coroutineScope {
                    chunk.map { file ->
                        async(Dispatchers.IO) { gate.withPermit { analyze(file) } }
                    }.awaitAll()
                }
            }
            chunk.zip(analyses).forEach { (file, analysis) ->
                val ex = existing[file.relativePath]
                if (analysis == null) {
                    failed++
                    failedPaths += file.relativePath
                    if (ex != null) seen += ex.fileId // Datei existiert, ist nur gerade nicht lesbar
                } else {
                    db.withTransaction {
                        val songId = resolveSongId(source, file, ex, analysis)
                        val isNew = dao.song(songId) == null
                        val prefer = source == FileSource.LOCAL ||
                            dao.filesOfSong(songId).none { it.source == FileSource.LOCAL && it.status == FileStatus.OK }
                        if (isNew || prefer) writeSong(songId, analysis, splitter, isNew)
                        val row = SongFileEntity(
                            fileId = ex?.fileId ?: 0,
                            songId = songId,
                            source = source,
                            relativePath = file.relativePath,
                            dropboxId = file.dropboxId ?: ex?.dropboxId,
                            rev = file.rev ?: ex?.rev,
                            contentHash = file.contentHash ?: ex?.contentHash,
                            size = file.size,
                            mtime = file.mtime,
                            bitrate = analysis.audio?.bitrateKbps,
                            sampleRate = analysis.audio?.sampleRate,
                            audioFingerprint = analysis.audioFingerprint,
                            status = FileStatus.OK,
                            lastSeen = now,
                            cacheState = ex?.cacheState ?: CacheState.NONE,
                        )
                        if (ex != null) {
                            dao.updateFile(row)
                            seen += ex.fileId
                            updated++
                        } else {
                            seen += dao.insertFile(row)
                            added++
                        }
                    }
                }
                onProgress(++done, discovered.size)
            }
        }

        var missing = 0
        var moved = 0
        db.withTransaction {
            if (unchangedIds.isNotEmpty()) unchangedIds.chunked(500).forEach { dao.touch(it, now) }
            if (restoredIds.isNotEmpty()) restoredIds.chunked(500).forEach { dao.setStatus(it, FileStatus.OK) }

            // Nicht mehr gefundene Dateien: verschoben (Song hat jetzt eine andere OK-Datei derselben Quelle) → Zeile löschen,
            // sonst als MISSING markieren. Der Song selbst wird nie gelöscht.
            val gone = existing.values.filter { it.fileId !in seen }
            val toDelete = mutableListOf<Long>()
            val toMissing = mutableListOf<Long>()
            for (row in gone) {
                val songId = row.songId
                val hasReplacement = songId != null && dao.filesOfSong(songId).any {
                    it.fileId != row.fileId && it.source == source && it.fileId in seen
                }
                when {
                    hasReplacement -> { toDelete += row.fileId; moved++ }
                    row.status == FileStatus.OK -> { toMissing += row.fileId; missing++ }
                }
            }
            toDelete.chunked(500).forEach { dao.deleteFiles(it) }
            toMissing.chunked(500).forEach { dao.setStatus(it, FileStatus.MISSING) }
            cleanupOrphans()
        }
        return IndexResult(added, updated, unchangedIds.size, missing, moved, failed, errors.toList(), failedPaths.sorted())
    }

    /** Teilt alle Songs nach geänderten Trennzeichen/Ausnahmen neu auf, ohne Dateien zu lesen. */
    suspend fun resplitAll(splitter: MultiValueSplitter) {
        db.withTransaction {
            for (song in dao.allSongs()) {
                val raw = RawValues.fromSong(song)
                val (albumId, artistDisplay) = applyMultiValues(song.songId, raw, splitter, song.albumTitleForResplit())
                dao.updateSong(song.copy(albumId = albumId ?: song.albumId, artistDisplay = artistDisplay))
            }
            cleanupOrphans()
        }
    }

    // ---------- Zuordnung ----------

    private suspend fun resolveSongId(
        source: FileSource,
        file: DiscoveredFile,
        existingRow: SongFileEntity?,
        analysis: Mp3Analysis,
    ): String {
        val tags = analysis.tags
        val fingerprint = analysis.audioFingerprint
        val key = metadataKeyOf(analysis)
        val duration = analysis.audio?.durationMs ?: 0

        // Plausibilität für ID/Metadaten-Treffer: gleiche Länge (±2 s). Schützt davor, dass eine Datei mit fremder
        // Dropcrate-ID (z. B. versehentlich übertragenes Tag) einem anderen Song zugeordnet wird.
        fun similarLength(song: SongEntity) =
            duration == 0L || song.durationMs == 0L || abs(song.durationMs - duration) <= MetadataKey.DURATION_TOLERANCE_MS

        // 1. Gleicher Pfad: Song behalten, solange es erkennbar derselbe ist (z. B. nur Tags geändert).
        existingRow?.songId?.let { currentId ->
            val current = dao.song(currentId)
            if (current != null) {
                val sameAudio = fingerprint != null &&
                    (existingRow.audioFingerprint == fingerprint || current.audioFingerprint == fingerprint)
                val sameId = tags.dropcrateId != null && tags.dropcrateId == current.dropcrateId && similarLength(current)
                val sameMeta = key != null && key == current.metadataKey && similarLength(current)
                if (sameAudio || sameId || sameMeta) return currentId
            }
        }
        // 2. Eigene ID im Tag (nur bei passender Länge)
        tags.dropcrateId?.let { id -> dao.songsByDropcrateId(id).firstOrNull { similarLength(it) }?.let { return it.songId } }
        // 3. Audio-Fingerabdruck
        if (fingerprint != null) pick(dao.songsByFingerprint(fingerprint), source, file)?.let { return it }
        // 4. Metadaten-Schlüssel + Dauer
        if (key != null) {
            val candidates = dao.songsByMetadataKey(key).filter {
                duration == 0L || it.durationMs == 0L || abs(it.durationMs - duration) <= MetadataKey.DURATION_TOLERANCE_MS
            }
            pick(candidates, source, file)?.let { return it }
        }
        return newId()
    }

    /** Bevorzugt Kandidaten mit gleichem relativen Pfad in einer anderen Quelle, dann solche ohne vorhandene Datei. */
    private suspend fun pick(candidates: List<SongEntity>, source: FileSource, file: DiscoveredFile): String? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates[0].songId
        val withFiles = candidates.map { it to dao.filesOfSong(it.songId) }
        withFiles.firstOrNull { (_, files) -> files.any { it.source != source && it.relativePath == file.relativePath } }
            ?.let { return it.first.songId }
        withFiles.firstOrNull { (_, files) -> files.none { it.status == FileStatus.OK } }?.let { return it.first.songId }
        return candidates.first().songId
    }

    // ---------- Schreiben ----------

    private suspend fun writeSong(songId: String, analysis: Mp3Analysis, splitter: MultiValueSplitter, isNew: Boolean) {
        val tags = analysis.tags
        val raw = RawValues(tags.artists, tags.albumArtists, tags.composers, tags.lyricists, tags.genres, tags.groupings)
        val coverKey = tags.cover?.let { coverStore.save(it.data) }
        val (albumId, artistDisplay) = applyMultiValues(songId, raw, splitter, tags.album, insertSongFirst = isNew)
        val old = if (isNew) null else dao.song(songId)
        val song = SongEntity(
            songId = songId,
            dropcrateId = tags.dropcrateId ?: old?.dropcrateId,
            audioFingerprint = analysis.audioFingerprint ?: old?.audioFingerprint,
            metadataKey = metadataKeyOf(analysis),
            title = tags.title,
            albumId = albumId,
            year = tags.year,
            trackNo = tags.trackNo,
            trackTotal = tags.trackTotal,
            discNo = tags.discNo,
            discTotal = tags.discTotal,
            durationMs = analysis.audio?.durationMs ?: tags.lengthMs ?: 0,
            hasLyrics = !tags.lyrics.isNullOrBlank(),
            dateAdded = old?.dateAdded ?: clock(),
            coverKey = coverKey,
            artistDisplay = artistDisplay,
            rawArtists = RawValues.join(raw.artists),
            rawAlbumArtists = RawValues.join(raw.albumArtists),
            rawComposers = RawValues.join(raw.composers),
            rawLyricists = RawValues.join(raw.lyricists),
            rawGenres = RawValues.join(raw.genres),
            rawGroupings = RawValues.join(raw.groupings),
        )
        dao.updateSong(song) // bei neuen Songs wurde in applyMultiValues bereits ein Platzhalter eingefügt
        if (albumId != null && coverKey != null) dao.setAlbumCoverIfMissing(albumId, coverKey)
        writeAlbumExtras(songId, albumId, raw, splitter, tags.alsoOn)
    }

    /** „Auch auf Album“: weitere Alben des Titels (TXXX:DROPCRATE_ALSO_ON) anlegen bzw. zuordnen. */
    private suspend fun writeAlbumExtras(
        songId: String,
        albumId: Long?,
        raw: RawValues,
        splitter: MultiValueSplitter,
        entries: List<io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum>,
    ) {
        dao.clearAlbumExtras(songId)
        if (entries.isEmpty()) return
        // Ohne eigenen Album-Künstler gilt der des Titels (wie beim Hauptalbum)
        val defaultKey = albumId?.let { dao.albumArtistKey(it) }
            ?: splitter.split(raw.albumArtists).ifEmpty { splitter.splitArtists(raw.artists).main.take(1) }.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
        val extras = entries.mapNotNull { e ->
            val key = e.albumArtist?.let { splitter.split(it).joinToString(MultiValueSplitter.WRITE_SEPARATOR) }?.takeIf { it.isNotEmpty() } ?: defaultKey
            val title = e.album.trim()
            val id = dao.albumId(title, key) ?: run {
                dao.insertAlbum(AlbumEntity(title = title, albumArtistDisplay = key, coverKey = null))
                dao.albumId(title, key)
            }
            id?.takeIf { it != albumId }?.let { SongAlbumExtraEntity(songId, it, e.disc, e.track) }
        }
        if (extras.isNotEmpty()) dao.insertAlbumExtras(extras.distinctBy { it.albumId })
        // Album-Künstler der weiteren Alben als Personen anlegen, damit sie in der Album-Künstler-Liste erscheinen
        entries.mapNotNull { it.albumArtist }.flatMap { splitter.split(it) }.distinct().forEach { personId(it) }
    }

    /**
     * Teilt die Rohwerte auf, schreibt Personen/Genres/Sammlungen des Songs neu und liefert Album-ID und Interpreten-Anzeige.
     * Bei neuen Songs wird vorher ein Platzhalter-Song eingefügt, damit die Fremdschlüssel gültig sind.
     */
    private suspend fun applyMultiValues(
        songId: String,
        raw: RawValues,
        splitter: MultiValueSplitter,
        albumTitle: String?,
        insertSongFirst: Boolean = false,
    ): Pair<Long?, String?> {
        // Interpreten mit Gastmusikern (Namen nach „feat.“/„ft.“)
        val artistSplit = splitter.splitArtists(raw.artists)
        val artists = artistSplit.main
        val albumArtistsTagged = splitter.split(raw.albumArtists)
        val albumArtists = albumArtistsTagged.ifEmpty { artists.ifEmpty { artistSplit.guests }.take(1) }
        val composers = splitter.split(raw.composers)
        val lyricists = splitter.split(raw.lyricists)
        val genres = splitter.split(raw.genres)
        val groupings = splitter.split(raw.groupings)

        val albumId = albumTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { title ->
            val albumArtistKey = albumArtists.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
            dao.albumId(title, albumArtistKey) ?: run {
                dao.insertAlbum(AlbumEntity(title = title, albumArtistDisplay = albumArtistKey, coverKey = null))
                dao.albumId(title, albumArtistKey)
            }
        }

        if (insertSongFirst && dao.song(songId) == null) dao.insertSong(placeholderSong(songId))

        dao.clearPersons(songId)
        dao.clearGenres(songId)
        dao.clearCollections(songId)
        val persons = mutableListOf<SongPersonCrossRef>()
        suspend fun addPersons(names: List<String>, role: PersonRole, inferred: Boolean = false, guest: Boolean = false, offset: Int = 0) {
            names.forEachIndexed { i, name -> persons += SongPersonCrossRef(songId, personId(name), role, offset + i, inferred, guest) }
        }
        addPersons(artists, PersonRole.ARTIST)
        addPersons(artistSplit.guests, PersonRole.ARTIST, guest = true, offset = artists.size)
        addPersons(albumArtists, PersonRole.ALBUM_ARTIST, inferred = albumArtistsTagged.isEmpty())
        addPersons(composers, PersonRole.COMPOSER)
        addPersons(lyricists, PersonRole.LYRICIST)
        dao.insertSongPersons(persons)
        dao.insertSongGenres(genres.map { SongGenreCrossRef(songId, genreId(it)) })
        dao.insertSongCollections(groupings.map { SongCollectionCrossRef(songId, collectionId(it)) })

        return albumId to MultiValueSplitter.displayArtists(artistSplit)
    }

    private suspend fun personId(name: String): Long =
        dao.personId(name) ?: run { dao.insertPerson(PersonEntity(name = name, sortName = null)); dao.personId(name)!! }

    private suspend fun genreId(name: String): Long =
        dao.genreId(name) ?: run { dao.insertGenre(GenreEntity(name = name)); dao.genreId(name)!! }

    private suspend fun collectionId(name: String): Long =
        dao.collectionId(name) ?: run { dao.insertCollection(CollectionEntity(name = name)); dao.collectionId(name)!! }

    private suspend fun cleanupOrphans() {
        dao.deleteOrphanAlbums()
        dao.deleteOrphanPersons()
        dao.deleteOrphanGenres()
        dao.deleteOrphanCollections()
    }

    private suspend fun SongEntity.albumTitleForResplit(): String? = albumId?.let { dao.albumTitle(it) }

    private fun metadataKeyOf(analysis: Mp3Analysis): String? {
        val t = analysis.tags
        val primary = t.albumArtists.firstOrNull() ?: t.artists.firstOrNull()
        return MetadataKey.of(t.title, primary, t.album, t.trackNo)
    }

    private fun placeholderSong(songId: String) = SongEntity(
        songId = songId, dropcrateId = null, audioFingerprint = null, metadataKey = null, title = null,
        albumId = null, year = null, trackNo = null, trackTotal = null, discNo = null, discTotal = null,
        durationMs = 0, hasLyrics = false, dateAdded = clock(), coverKey = null, artistDisplay = null,
        rawArtists = "", rawAlbumArtists = "", rawComposers = "", rawLyricists = "", rawGenres = "", rawGroupings = "",
    )
}

/** Rohwerte der mehrwertigen Felder, wie sie im Tag stehen. */
internal data class RawValues(
    val artists: List<String>,
    val albumArtists: List<String>,
    val composers: List<String>,
    val lyricists: List<String>,
    val genres: List<String>,
    val groupings: List<String>,
) {
    companion object {
        private const val SEP = '\u001F'
        fun join(values: List<String>) = values.joinToString(SEP.toString())
        fun parse(value: String) = if (value.isEmpty()) emptyList() else value.split(SEP)
        fun fromSong(s: SongEntity) = RawValues(
            parse(s.rawArtists), parse(s.rawAlbumArtists), parse(s.rawComposers),
            parse(s.rawLyricists), parse(s.rawGenres), parse(s.rawGroupings),
        )
    }
}
