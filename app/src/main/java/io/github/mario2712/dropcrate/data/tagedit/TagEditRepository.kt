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
import io.github.mario2712.dropcrate.data.tags.TagField
import io.github.mario2712.dropcrate.data.tags.TrackTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Geladene Songs für den Tag-Editor. */
data class EditSession(
    val songIds: List<String>,
    val files: Map<String, File>,
    val values: Map<TagField, FieldValue>,
    /** Cover des ersten Songs (Vorschau); bei Mehrfachauswahl nur, wenn alle dasselbe Cover haben. */
    val cover: ByteArray?,
    val coverMixed: Boolean,
    /** Songs ohne lokale Datei (z. B. nur in der Dropbox) – in M5 noch nicht bearbeitbar. */
    val notEditable: Int,
) {
    val isBatch: Boolean get() = files.size > 1
}

/** [songIds] = erfolgreich geschriebene Songs (z. B. um laufende Wiedergabe-Metadaten zu aktualisieren). */
data class SaveResult(val saved: Int, val failed: List<String>, val songIds: List<String> = emptyList())

class TagEditRepository(
    private val browse: BrowseDao,
    private val settings: LibrarySettings,
    private val scanner: LibraryScanner,
) {
    suspend fun load(songIds: List<String>): EditSession = withContext(Dispatchers.IO) {
        val root = File(settings.currentLocalRoot())
        val rows = songIds.distinct().chunked(500).flatMap { browse.playable(it) }.filter { it.source == FileSource.LOCAL }.associateBy { it.songId }
        val files = songIds.distinct().mapNotNull { id ->
            rows[id]?.let { File(root, it.relativePath) }?.takeIf { it.isFile }?.let { id to it }
        }.toMap()
        val tags = files.values.map { f -> FileByteSource(f).use { Mp3Analyzer.analyze(it).tags } }
        val covers = tags.map { it.cover?.data }
        val first = covers.firstOrNull()
        val sameCover = covers.all { it?.contentEquals(first) ?: (first == null) }
        EditSession(
            songIds = files.keys.toList(),
            files = files,
            values = TagEditModel.combine(tags),
            cover = if (sameCover) first else null,
            coverMixed = !sameCover,
            notEditable = songIds.distinct().size - files.size,
        )
    }

    /** Schreibt die Änderungen in alle Dateien der Sitzung und startet anschließend einen Scan. */
    suspend fun save(session: EditSession, edited: Map<TagField, String>, cover: CoverChange?): SaveResult =
        withContext(Dispatchers.IO) {
            val splitter = scanner.splitter()
            val fields = TagEditModel.changes(session.values, edited, splitter)
            val saved = mutableListOf<String>()
            val failed = mutableListOf<String>()
            for ((songId, file) in session.files) {
                val changes = TagChanges(fields, cover, dropcrateId = songId)
                runCatching { Mp3TagWriter.write(file, changes) }
                    .onSuccess { saved += songId }
                    .onFailure { failed += "${file.name}: ${it.message}" }
            }
            // Auf den Scan warten, damit die Datenbank die neuen Tags kennt, bevor die Wiedergabe aktualisiert wird.
            scanner.scanLocal()?.join()
            SaveResult(saved.size, failed, saved)
        }

    /** Verschiebt ein Genre bei allen betroffenen Songs in die Sammlungen (COL-03). */
    suspend fun genreToCollection(genreId: Long, genreName: String): SaveResult = withContext(Dispatchers.IO) {
        val root = File(settings.currentLocalRoot())
        val splitter = scanner.splitter()
        val songIds = browse.songIdsOfGenre(genreId)
        val rows = songIds.chunked(500).flatMap { browse.playable(it) }.filter { it.source == FileSource.LOCAL }.associateBy { it.songId }
        val saved = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (songId in songIds) {
            val row = rows[songId]
            val file = row?.let { File(root, it.relativePath) }?.takeIf { it.isFile }
            if (file == null) { failed += "$songId: keine lokale Datei"; continue }
            val tags: TrackTags = FileByteSource(file).use { Mp3Analyzer.analyze(it).tags }
            val (genres, collections) = TagEditModel.moveGenreToCollection(
                splitter.split(tags.genres), splitter.split(tags.groupings), genreName,
            )
            val changes = TagChanges(mapOf(TagField.GENRE to genres, TagField.GROUPING to collections), dropcrateId = songId)
            runCatching { Mp3TagWriter.write(file, changes) }
                .onSuccess { saved += songId }
                .onFailure { failed += "${file.name}: ${it.message}" }
        }
        scanner.scanLocal()?.join()
        SaveResult(saved.size, failed, saved)
    }
}
