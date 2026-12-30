package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.db.BrowseDao
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.tags.CoverChange
import io.github.mario2712.dropcrate.data.tags.FileByteSource
import io.github.mario2712.dropcrate.data.tags.Mp3Analyzer
import io.github.mario2712.dropcrate.data.tags.Mp3TagWriter
import io.github.mario2712.dropcrate.data.tags.TagChanges
import io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum
import io.github.mario2712.dropcrate.data.tags.TagField
import io.github.mario2712.dropcrate.data.tags.TrackTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Geladene Songs für den Tag-Editor. */
data class EditSession(
    /** Alle bearbeitbaren Songs (lokal und/oder Dropbox). */
    val songIds: List<String>,
    /** Songs mit lokaler Datei – werden sofort geschrieben (Dropbox-Kopie folgt über den Ausgang). */
    val files: Map<String, File>,
    val values: Map<TagField, FieldValue>,
    /** Cover des ersten Songs (Vorschau); bei Mehrfachauswahl nur, wenn alle dasselbe Cover haben. */
    val cover: ByteArray?,
    val coverMixed: Boolean,
    /** Songs ganz ohne verfügbare Datei. */
    val notEditable: Int,
    /** Songs nur in der Dropbox – werden über den Ausgang geändert (EDT-05). */
    val remoteOnly: List<String> = emptyList(),
    /** Von den reinen Dropbox-Titeln konnten keine Tags gelesen werden (offline / Netz gesperrt). */
    val remoteUnread: Int = 0,
    /** Dateiname ohne Endung (nur bei einem einzelnen Titel) – Anhaltspunkt, wenn kein Titel-Tag vorhanden ist. */
    val fileTitle: String? = null,
) {
    val isBatch: Boolean get() = songIds.size > 1
}

/**
 * [songIds] = erfolgreich geschriebene Songs (z. B. um laufende Wiedergabe-Metadaten zu aktualisieren),
 * [queued] = Dropbox-Kopien, deren Änderung im Ausgang auf den Upload wartet.
 */
data class SaveResult(val saved: Int, val failed: List<String>, val songIds: List<String> = emptyList(), val queued: Int = 0)

class TagEditRepository(
    private val browse: BrowseDao,
    private val settings: LibrarySettings,
    private val scanner: LibraryScanner,
    private val dropbox: io.github.mario2712.dropcrate.data.dropbox.DropboxSync,
    private val outbox: TagOutbox,
) {
    /** Vorhandene Werte für die Vorschläge beim Tippen (EDT-01). */
    suspend fun suggestionCandidates(): Map<TagField, List<String>> = withContext(Dispatchers.IO) {
        TagSuggest.candidates(
            personsByRole = browse.personNamesWithRole().groupBy({ it.role.name }, { it.name }),
            genres = browse.genreNames(),
            collections = browse.collectionNames(),
            albums = browse.albumTitles(),
        )
    }

    suspend fun splitter() = scanner.splitter()

    suspend fun load(songIds: List<String>): EditSession = withContext(Dispatchers.IO) {
        val root = File(settings.currentLocalRoot())
        val ids = songIds.distinct()
        val allRows = ids.chunked(500).flatMap { browse.playable(it) }.associateBy { it.songId }
        val files = ids.mapNotNull { id ->
            allRows[id]?.takeIf { it.source == FileSource.LOCAL }?.let { File(root, it.relativePath) }?.takeIf { it.isFile }?.let { id to it }
        }.toMap()
        val localTags = files.values.map { f -> FileByteSource(f).use { Mp3Analyzer.analyze(it).tags } }
        // Reine Dropbox-Titel: Tags per Range lesen (begrenzt), noch nicht hochgeladene Änderungen darüberlegen.
        val remoteRows = ids.mapNotNull { allRows[it] }.filter { it.source == FileSource.DROPBOX && it.dropboxId != null && it.songId !in files }
        // Parallel lesen (je Titel zwei kleine Range-Anfragen), sonst dauert das Öffnen bei Alben lange.
        val gate = kotlinx.coroutines.sync.Semaphore(REMOTE_PARALLELISM)
        val remoteTags = kotlinx.coroutines.coroutineScope {
            remoteRows.take(MAX_REMOTE_PREVIEW).map { r ->
                async {
                    gate.withPermit {
                        runCatching { dropbox.openRemote(r.dropboxId!!, r.size).use { Mp3Analyzer.analyze(it).tags } }.getOrNull()
                    }
                }
            }.awaitAll().filterNotNull()
        }
        val tags = localTags + remoteTags
        val covers = tags.map { it.cover?.data }
        val first = covers.firstOrNull()
        val sameCover = covers.all { it?.contentEquals(first) ?: (first == null) }
        var values = TagEditModel.combine(tags)
        if (files.isEmpty() && remoteRows.size == 1) {
            val pending = outbox.pendingFields(remoteRows[0].songId)
            values = values + pending.mapValues { (_, v) -> FieldValue(v) }
        }
        val editable = ids.filter { it in files || remoteRows.any { r -> r.songId == it } }
        EditSession(
            songIds = editable,
            files = files,
            values = values,
            cover = if (sameCover) first else null,
            coverMixed = !sameCover,
            notEditable = ids.size - editable.size,
            remoteOnly = remoteRows.map { it.songId },
            remoteUnread = remoteRows.take(MAX_REMOTE_PREVIEW).size - remoteTags.size,
            fileTitle = editable.singleOrNull()?.let { allRows[it]?.relativePath }?.let(io.github.mario2712.dropcrate.data.library.FolderTree::titleFromFile),
        )
    }

    /**
     * Schreibt die Änderungen: lokale Dateien sofort (danach Scan), Dropbox-Kopien über den Ausgang (EDT-06/07).
     */
    suspend fun save(session: EditSession, edited: Map<TagField, String>, cover: CoverChange?): SaveResult =
        withContext(Dispatchers.IO) {
            val splitter = scanner.splitter()
            val fields = TagEditModel.changes(session.values, edited, splitter)
            val saved = mutableListOf<String>()
            val failed = mutableListOf<String>()
            var queued = 0
            for ((songId, file) in session.files) {
                val changes = TagChanges(fields, cover, dropcrateId = songId)
                runCatching { Mp3TagWriter.write(file, changes) }
                    .onSuccess {
                        saved += songId
                        if (outbox.enqueue(songId, fromLocal = true, fields = emptyMap(), cover = null)) queued++
                    }
                    .onFailure { failed += "${file.name}: ${it.message}" }
            }
            var remoteQueued = 0
            for (songId in session.remoteOnly) {
                if (outbox.enqueue(songId, fromLocal = false, fields = fields, cover = cover)) { queued++; remoteQueued++ }
                else failed += "$songId: keine Dropbox-Datei"
            }
            // Auf den Scan warten, damit die Datenbank die neuen Tags kennt, bevor die Wiedergabe aktualisiert wird.
            if (session.files.isNotEmpty()) scanner.scanLocal()?.join()
            SaveResult(saved.size + remoteQueued, failed, saved, queued)
        }

    /** Verschiebt ein Genre bei allen betroffenen Songs in die Sammlungen (COL-03). */
    suspend fun genreToCollection(genreId: Long, genreName: String): SaveResult = withContext(Dispatchers.IO) {
        val splitter = scanner.splitter()
        rewriteEach(browse.songIdsOfGenre(genreId)) { _, tags, pending ->
            val (genres, collections) = TagEditModel.moveGenreToCollection(
                pending[TagField.GENRE]?.let(splitter::split) ?: splitter.split(tags.genres),
                pending[TagField.GROUPING]?.let(splitter::split) ?: splitter.split(tags.groupings),
                genreName,
            )
            mapOf(TagField.GENRE to genres, TagField.GROUPING to collections)
        }
    }

    /**
     * „Auch auf Album“ für mehrere Titel: jeder bekommt [album] mit fortlaufender Nummer ab [firstTrack], in der
     * Reihenfolge von [songIds] (Markier-Reihenfolge). Vorhandene Einträge anderer Alben bleiben erhalten, ein
     * bestehender Eintrag für dasselbe Album wird ersetzt.
     */
    suspend fun addAlsoOn(songIds: List<String>, album: AlsoOnAlbum, firstTrack: Int?): SaveResult = withContext(Dispatchers.IO) {
        rewriteEach(songIds) { index, tags, pending ->
            val current = pending[TagField.ALSO_ON]?.lines()?.mapNotNull(AlsoOnAlbum::parse) ?: tags.alsoOn
            val entry = album.copy(track = firstTrack?.let { it + index })
            val merged = current.filterNot { it.album.equals(album.album, ignoreCase = true) } + entry
            mapOf(TagField.ALSO_ON to merged.joinToString("\n") { it.encode() })
        }
    }

    /** Liest die Tags jedes Songs (lokal oder Dropbox), wendet [transform] an und schreibt das Ergebnis. */
    private suspend fun rewriteEach(
        songIds: List<String>,
        transform: (index: Int, tags: TrackTags, pending: Map<TagField, String>) -> Map<TagField, String>,
    ): SaveResult {
        val root = File(settings.currentLocalRoot())
        val rows = songIds.chunked(500).flatMap { browse.playable(it) }.associateBy { it.songId }
        val saved = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var queued = 0
        var localChanged = false
        songIds.forEachIndexed { index, songId ->
            val row = rows[songId]
            val file = row?.takeIf { it.source == FileSource.LOCAL }?.let { File(root, it.relativePath) }?.takeIf { it.isFile }
            val result = runCatching {
                val tags: TrackTags = when {
                    file != null -> FileByteSource(file).use { Mp3Analyzer.analyze(it).tags }
                    row?.source == FileSource.DROPBOX && row.dropboxId != null ->
                        dropbox.openRemote(row.dropboxId, row.size).use { Mp3Analyzer.analyze(it).tags }
                    else -> throw java.io.IOException("keine Datei")
                }
                val pending = if (file == null) outbox.pendingFields(songId) else emptyMap()
                val fields = transform(index, tags, pending)
                if (file != null) {
                    Mp3TagWriter.write(file, TagChanges(fields, dropcrateId = songId))
                    localChanged = true
                    if (outbox.enqueue(songId, fromLocal = true, fields = emptyMap(), cover = null)) queued++
                } else if (outbox.enqueue(songId, fromLocal = false, fields = fields, cover = null)) {
                    queued++
                }
            }
            result.onSuccess { saved += songId }.onFailure { failed += "${file?.name ?: row?.relativePath ?: songId}: ${it.message}" }
        }
        if (localChanged) scanner.scanLocal()?.join()
        return SaveResult(saved.size, failed, saved, queued)
    }

    companion object {
        /** Höchstens so viele reine Dropbox-Titel werden für die Anzeige gelesen (Mehrfachauswahl). */
        const val MAX_REMOTE_PREVIEW = 30
        const val REMOTE_PARALLELISM = 8
    }
}
