package io.github.mario2712.dropcrate.data.tags

/** Eingebettetes Bild (Cover). */
class EmbeddedPicture(val mimeType: String, val pictureType: Int, val data: ByteArray)

/**
 * Formatunabhängige Sicht auf die Tags eines Songs.
 * Mehrwertige Felder enthalten die **Rohwerte** (z. B. "A; B" als ein Eintrag oder native Mehrfachwerte);
 * das Aufteilen nach den Trennzeichen des Benutzers übernimmt der [MultiValueSplitter] beim Indexieren.
 */
data class TrackTags(
    val title: String? = null,
    val artists: List<String> = emptyList(),
    val albumArtists: List<String> = emptyList(),
    val album: String? = null,
    val composers: List<String> = emptyList(),
    val lyricists: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    /** Sammlungen (Grouping, ID3 TIT1). */
    val groupings: List<String> = emptyList(),
    val year: Int? = null,
    val trackNo: Int? = null,
    val trackTotal: Int? = null,
    val discNo: Int? = null,
    val discTotal: Int? = null,
    val comment: String? = null,
    val lyrics: String? = null,
    /** TCMP = "1" (Kompilation, z. B. von iTunes gesetzt). */
    val compilation: Boolean = false,
    /** Eigene stabile ID (TXXX:DROPCRATE_ID). */
    val dropcrateId: String? = null,
    /** Weitere Alben dieses Titels (TXXX:DROPCRATE_ALSO_ON). */
    val alsoOn: List<AlsoOnAlbum> = emptyList(),
    val sortTitle: String? = null,
    val sortArtist: String? = null,
    val sortAlbumArtist: String? = null,
    val sortAlbum: String? = null,
    /** Dauer laut TLEN-Frame (nur Fallback). */
    val lengthMs: Long? = null,
    val cover: EmbeddedPicture? = null,
) {
    companion object {
        const val DROPCRATE_ID_DESCRIPTION = "DROPCRATE_ID"
        const val ALSO_ON_DESCRIPTION = "DROPCRATE_ALSO_ON"

        /** Baut [TrackTags] aus einem ID3v2-Tag, ergänzt um fehlende Felder aus ID3v1. */
        fun from(v2: Id3v2Tag?, v1: Id3v1Tag?): TrackTags {
            fun texts(id: String) = v2?.text(id).orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            fun first(id: String) = v2?.firstText(id)?.trim()?.ifEmpty { null }

            val (trackNo, trackTotal) = parseNumberPair(first("TRCK"))
            val (discNo, discTotal) = parseNumberPair(first("TPOS"))
            val year = parseYear(first("TDRC")) ?: parseYear(first("TYER")) ?: parseYear(first("TDOR")) ?: parseYear(first("TORY"))

            val languageFrames = v2?.frames.orEmpty().filterIsInstance<Id3Frame.LanguageText>()
            val comment = languageFrames
                .filter { it.id == "COMM" && it.text.isNotBlank() }
                // iTunes-interne Kommentare (iTunNORM, iTunSMPB …) ignorieren
                .firstOrNull { !it.description.startsWith("iTun") }?.text?.trim()
            val lyrics = languageFrames.firstOrNull { it.id == "USLT" && it.text.isNotBlank() }?.text?.trim()

            val pictures = v2?.frames.orEmpty().filterIsInstance<Id3Frame.Picture>().filter { it.data.isNotEmpty() }
            val cover = (pictures.firstOrNull { it.pictureType == 3 } ?: pictures.firstOrNull())
                ?.let { EmbeddedPicture(it.mimeType, it.pictureType, it.data) }

            val v2Genres = texts("TCON").map(Id3Genres::resolve).filter { it.isNotEmpty() }

            return TrackTags(
                title = first("TIT2") ?: v1?.title,
                artists = texts("TPE1").ifEmpty { listOfNotNull(v1?.artist) },
                albumArtists = texts("TPE2"),
                album = first("TALB") ?: v1?.album,
                composers = texts("TCOM"),
                lyricists = texts("TEXT"),
                genres = v2Genres.ifEmpty { listOfNotNull(v1?.genre) },
                groupings = texts("TIT1"),
                year = year ?: v1?.year,
                trackNo = trackNo ?: v1?.track,
                trackTotal = trackTotal,
                discNo = discNo,
                discTotal = discTotal,
                comment = comment ?: v1?.comment,
                compilation = first("TCMP")?.trim() == "1",
                lyrics = lyrics,
                dropcrateId = v2?.userText(DROPCRATE_ID_DESCRIPTION)?.firstOrNull { it.isNotBlank() }?.trim(),
                alsoOn = v2?.userText(ALSO_ON_DESCRIPTION).orEmpty().flatMap { it.lines() }.mapNotNull(AlsoOnAlbum::parse),
                sortTitle = first("TSOT"),
                sortArtist = first("TSOP"),
                sortAlbumArtist = first("TSO2"),
                sortAlbum = first("TSOA"),
                lengthMs = first("TLEN")?.toLongOrNull()?.takeIf { it > 0 },
                cover = cover,
            )
        }

        /** "3/12" → (3, 12), "07" → (7, null), Unsinn → (null, null). */
        internal fun parseNumberPair(value: String?): Pair<Int?, Int?> {
            if (value.isNullOrBlank()) return null to null
            val parts = value.split('/')
            val n = parts.getOrNull(0)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            val total = parts.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
            return n to total
        }

        /** Liest die Jahreszahl aus "2012", "2012-05-04", "2012-05-04T10:00" usw. */
        internal fun parseYear(value: String?): Int? {
            if (value.isNullOrBlank()) return null
            val digits = value.trim().take(4)
            return digits.toIntOrNull()?.takeIf { digits.length == 4 && it in 1000..9999 }
        }
    }
}


/**
 * Ein weiteres Album, auf dem derselbe Titel erscheint („Auch auf Album“), z. B. der Main Title einer Serie auf den
 * Soundtracks mehrerer Staffeln. Gespeichert als „Album | Album-Künstler | CD | Nr.“; leerer Album-Künstler = wie beim Titel.
 */
data class AlsoOnAlbum(val album: String, val albumArtist: String? = null, val disc: Int? = null, val track: Int? = null) {
    fun encode(): String = listOf(album.trim(), albumArtist?.trim().orEmpty(), disc?.toString().orEmpty(), track?.toString().orEmpty())
        .joinToString(" | ").trimEnd(' ', '|')

    companion object {
        fun parse(line: String): AlsoOnAlbum? {
            val parts = line.split('|').map { it.trim() }
            val album = parts.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return null
            return AlsoOnAlbum(
                album = album,
                albumArtist = parts.getOrNull(1)?.takeIf { it.isNotEmpty() },
                disc = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 },
                track = parts.getOrNull(3)?.toIntOrNull()?.takeIf { it > 0 },
            )
        }
    }
}
