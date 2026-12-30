package io.github.mario2712.dropcrate.data.tags

/** Bearbeitbare Felder des Tag-Editors (EDT-01). */
enum class TagField(val label: String, val multiValue: Boolean = false) {
    TITLE("Titel"),
    ALBUM("Album"),
    ARTIST("Interpret", multiValue = true),
    ALBUM_ARTIST("Album-Künstler", multiValue = true),
    COMPOSER("Komponist", multiValue = true),
    GENRE("Genre", multiValue = true),
    GROUPING("Sammlung", multiValue = true),
    LYRICIST("Songtexter", multiValue = true),
    TRACK("Titel-Nr."),
    TRACK_TOTAL("Titel gesamt"),
    DISC("CD-Nr."),
    DISC_TOTAL("CD gesamt"),
    YEAR("Jahr"),
    COMMENT("Kommentar"),
    LYRICS("Songtext"),
    /** Kompilations-Flag (TCMP, wie iTunes): "1" = Teil einer Kompilation, leer = nein. Nicht als Textfeld im Editor. */
    COMPILATION("Kompilation"),
    /**
     * Weitere Alben, auf denen derselbe Titel erscheint (TXXX:DROPCRATE_ALSO_ON), eine Zeile je Album im Format
     * „Album | Album-Künstler | CD | Nr.“. Nur in Dropcrate ausgewertet; andere Apps ignorieren den Eintrag.
     */
    ALSO_ON("Auch auf Album"),
}

sealed interface CoverChange {
    data object Remove : CoverChange
    class Set(val data: ByteArray, val mimeType: String = "image/jpeg") : CoverChange
}

/**
 * Zu schreibende Änderungen. Nur enthaltene Felder werden verändert; ein leerer Wert entfernt das Feld.
 * Mehrwertige Felder werden bereits normalisiert ("A; B") übergeben.
 */
data class TagChanges(
    val fields: Map<TagField, String> = emptyMap(),
    val cover: CoverChange? = null,
    /** Eigene ID (TXXX:DROPCRATE_ID), wird nur gesetzt, wenn noch keine vorhanden ist (EDT-10). */
    val dropcrateId: String? = null,
) {
    val isEmpty: Boolean get() = fields.isEmpty() && cover == null && dropcrateId == null

    /** Wendet die Änderungen auf eine Frame-Liste an (unbekannte/andere Frames bleiben erhalten). */
    fun applyTo(original: List<Id3Frame>): List<Id3Frame> {
        val frames = original.filter { it.id.length == 4 && it.id !in Id3v2Writer.OBSOLETE_IN_V24 }.toMutableList()
        val v23Year = original.filterIsInstance<Id3Frame.Text>().firstOrNull { it.id == "TYER" }?.values?.firstOrNull()
        // Jahr aus v2.3 (TYER) nach TDRC übernehmen, falls nicht ohnehin geändert
        if (TagField.YEAR !in fields && v23Year != null && frames.none { it.id == "TDRC" }) {
            frames += Id3Frame.Text("TDRC", listOf(v23Year))
        }

        fun setText(id: String, value: String?) {
            frames.removeAll { it.id == id }
            if (!value.isNullOrBlank()) frames += Id3Frame.Text(id, listOf(value.trim()))
        }

        for ((field, raw) in fields) {
            val value = raw.trim()
            when (field) {
                TagField.TITLE -> setText("TIT2", value)
                TagField.ALBUM -> setText("TALB", value)
                TagField.ARTIST -> setText("TPE1", value)
                TagField.ALBUM_ARTIST -> setText("TPE2", value)
                TagField.COMPOSER -> setText("TCOM", value)
                TagField.GENRE -> setText("TCON", value)
                TagField.GROUPING -> setText("TIT1", value)
                TagField.LYRICIST -> setText("TEXT", value)
                TagField.YEAR -> setText("TDRC", value)
                TagField.COMPILATION -> setText("TCMP", value.takeIf { it == "1" }.orEmpty())
                TagField.ALSO_ON -> {
                    frames.removeAll { it is Id3Frame.UserText && it.description.equals(TrackTags.ALSO_ON_DESCRIPTION, true) }
                    val lines = value.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (lines.isNotEmpty()) frames += Id3Frame.UserText(TrackTags.ALSO_ON_DESCRIPTION, lines)
                }
                TagField.TRACK, TagField.TRACK_TOTAL, TagField.DISC, TagField.DISC_TOTAL -> Unit // unten zusammengefasst
                TagField.COMMENT -> {
                    frames.removeAll { it is Id3Frame.LanguageText && it.id == "COMM" && !it.description.startsWith("iTun") }
                    if (value.isNotEmpty()) frames += Id3Frame.LanguageText("COMM", "eng", "", value)
                }
                TagField.LYRICS -> {
                    frames.removeAll { it.id == "USLT" }
                    if (raw.isNotBlank()) frames += Id3Frame.LanguageText("USLT", "eng", "", raw.trimEnd())
                }
            }
        }
        combinePair(frames, "TRCK", TagField.TRACK, TagField.TRACK_TOTAL)
        combinePair(frames, "TPOS", TagField.DISC, TagField.DISC_TOTAL)

        when (val c = cover) {
            CoverChange.Remove -> frames.removeAll { it is Id3Frame.Picture }
            is CoverChange.Set -> {
                frames.removeAll { it is Id3Frame.Picture }
                frames += Id3Frame.Picture(c.mimeType, 3, "", c.data)
            }
            null -> Unit
        }

        if (dropcrateId != null) {
            val has = frames.any { it is Id3Frame.UserText && it.description.equals(TrackTags.DROPCRATE_ID_DESCRIPTION, true) && it.values.any(String::isNotBlank) }
            if (!has) frames += Id3Frame.UserText(TrackTags.DROPCRATE_ID_DESCRIPTION, listOf(dropcrateId))
        }
        return frames
    }

    /** "Nummer/Gesamt"-Felder (TRCK, TPOS): geänderte Teile übernehmen, den anderen Teil beibehalten. */
    private fun combinePair(frames: MutableList<Id3Frame>, id: String, numberField: TagField, totalField: TagField) {
        if (numberField !in fields && totalField !in fields) return
        val existing = frames.filterIsInstance<Id3Frame.Text>().firstOrNull { it.id == id }?.values?.firstOrNull()
        val (oldNumber, oldTotal) = TrackTags.parseNumberPair(existing)
        val number = if (numberField in fields) fields.getValue(numberField).trim().toIntOrNull()?.takeIf { it > 0 } else oldNumber
        val total = if (totalField in fields) fields.getValue(totalField).trim().toIntOrNull()?.takeIf { it > 0 } else oldTotal
        frames.removeAll { it.id == id }
        val text = when {
            number != null && total != null -> "$number/$total"
            number != null -> "$number"
            total != null -> "0/$total"
            else -> null
        }
        if (text != null) frames += Id3Frame.Text(id, listOf(text))
    }
}
