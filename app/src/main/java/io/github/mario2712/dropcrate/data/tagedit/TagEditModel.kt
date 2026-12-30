package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import io.github.mario2712.dropcrate.data.tags.TagField
import io.github.mario2712.dropcrate.data.tags.TrackTags

/** Anzeige-Wert eines Feldes; [mixed] = bei Mehrfachauswahl unterschiedlich („<mehrere Werte>“, EDT-03). */
data class FieldValue(val value: String, val mixed: Boolean = false)

/** Reine Logik des Tag-Editors (ohne Android), damit sie vollständig getestet werden kann. */
object TagEditModel {

    fun valueOf(tags: TrackTags, field: TagField): String = when (field) {
        TagField.TITLE -> tags.title.orEmpty()
        TagField.ALBUM -> tags.album.orEmpty()
        TagField.ARTIST -> join(tags.artists)
        TagField.ALBUM_ARTIST -> join(tags.albumArtists)
        TagField.COMPOSER -> join(tags.composers)
        TagField.GENRE -> join(tags.genres)
        TagField.GROUPING -> join(tags.groupings)
        TagField.LYRICIST -> join(tags.lyricists)
        TagField.TRACK -> tags.trackNo?.toString().orEmpty()
        TagField.TRACK_TOTAL -> tags.trackTotal?.toString().orEmpty()
        TagField.DISC -> tags.discNo?.toString().orEmpty()
        TagField.DISC_TOTAL -> tags.discTotal?.toString().orEmpty()
        TagField.YEAR -> tags.year?.toString().orEmpty()
        TagField.COMMENT -> tags.comment.orEmpty()
        TagField.LYRICS -> tags.lyrics.orEmpty()
        TagField.COMPILATION -> if (tags.compilation) "1" else ""
        TagField.ALSO_ON -> tags.alsoOn.joinToString("\n") { it.encode() }
    }

    /** Fasst die Werte mehrerer Songs zusammen; unterschiedliche Werte ergeben [FieldValue.mixed]. */
    fun combine(all: List<TrackTags>): Map<TagField, FieldValue> = TagField.entries.associateWith { field ->
        val values = all.map { valueOf(it, field) }.distinct()
        when {
            values.isEmpty() -> FieldValue("")
            values.size == 1 -> FieldValue(values[0])
            else -> FieldValue("", mixed = true)
        }
    }

    /**
     * Normalisiert eine Eingabe für das Schreiben: Mehrwertfelder werden mit den Trennzeichen/Ausnahmen des
     * Benutzers aufgeteilt und als "A; B" verbunden (TAG-04); Zahlenfelder nur Ziffern; Lyrics bleiben unverändert.
     */
    fun normalize(field: TagField, input: String, splitter: MultiValueSplitter): String = when {
        // Interpret: Gastmusiker (nach „feat.“/„ft.“) bleiben als „A; B feat. C; D“ erhalten
        field == TagField.ARTIST -> splitter.splitArtists(listOf(input)).let { s ->
            val main = s.main.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
            when {
                s.guests.isEmpty() -> main
                main.isEmpty() -> s.guests.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
                else -> main + " feat. " + s.guests.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
            }
        }
        field.multiValue -> splitter.split(input).joinToString(MultiValueSplitter.WRITE_SEPARATOR)
        field in NUMBER_FIELDS -> input.trim().filter { it.isDigit() }.trimStart('0')
        field == TagField.LYRICS -> input
        field == TagField.ALSO_ON -> input.lines().mapNotNull { io.github.mario2712.dropcrate.data.tags.AlsoOnAlbum.parse(it)?.encode() }.joinToString("\n")
        else -> input.trim()
    }

    /** Liefert nur die vom Benutzer tatsächlich geänderten Felder, normalisiert. */
    fun changes(
        original: Map<TagField, FieldValue>,
        edited: Map<TagField, String>,
        splitter: MultiValueSplitter,
    ): Map<TagField, String> = edited.mapNotNull { (field, input) ->
        val normalized = normalize(field, input, splitter)
        val before = original[field]
        val unchanged = before != null && !before.mixed && normalize(field, before.value, splitter) == normalized
        if (unchanged) null else field to normalized
    }.toMap()

    /** „Genre → Sammlung verschieben“ (COL-03): neue Genre- und Sammlungswerte eines Songs. */
    fun moveGenreToCollection(
        genres: List<String>,
        collections: List<String>,
        name: String,
    ): Pair<String, String> {
        val newGenres = genres.filterNot { it.equals(name, ignoreCase = true) }
        val newCollections = if (collections.any { it.equals(name, ignoreCase = true) }) collections else collections + name
        return join(newGenres) to join(newCollections)
    }

    private val NUMBER_FIELDS = setOf(TagField.TRACK, TagField.TRACK_TOTAL, TagField.DISC, TagField.DISC_TOTAL, TagField.YEAR)

    private fun join(values: List<String>) = values.joinToString(MultiValueSplitter.WRITE_SEPARATOR)
}
