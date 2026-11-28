package io.github.mario2712.dropcrate.data.tags

/** ID3v1/v1.1-Tag (die letzten 128 Bytes einer MP3-Datei). */
data class Id3v1Tag(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    val comment: String?,
    val track: Int?,
    val genre: String?,
)

object Id3v1Reader {
    const val SIZE = 128

    fun read(source: ByteSource): Id3v1Tag? {
        if (source.size < SIZE) return null
        return parse(source.read(source.size - SIZE, SIZE))
    }

    fun parse(b: ByteArray): Id3v1Tag? {
        if (b.size != SIZE || b[0] != 'T'.code.toByte() || b[1] != 'A'.code.toByte() || b[2] != 'G'.code.toByte()) return null
        fun field(start: Int, length: Int): String? {
            var end = start
            while (end < start + length && b[end].toInt() != 0) end++
            return String(b, start, end - start, Charsets.ISO_8859_1).trim().ifEmpty { null }
        }
        // v1.1: Byte 125 = 0 und Byte 126 ≠ 0 → Tracknummer
        val isV11 = b[125].toInt() == 0 && b[126].toInt() != 0
        val genreIndex = b[127].toInt() and 0xFF
        return Id3v1Tag(
            title = field(3, 30),
            artist = field(33, 30),
            album = field(63, 30),
            year = field(93, 4)?.toIntOrNull()?.takeIf { it in 1000..9999 },
            comment = field(97, if (isV11) 28 else 30),
            track = if (isV11) (b[126].toInt() and 0xFF) else null,
            genre = Id3Genres.byIndex(genreIndex),
        )
    }
}

/** Erkennung eines APE-Tags am Dateiende (vor einem evtl. ID3v1-Tag), nur um den Audiobereich korrekt abzugrenzen. */
object ApeTagLocator {
    private const val FOOTER_SIZE = 32

    /** Größe des APE-Tags inkl. Header/Footer, das vor [endOffset] endet, oder 0. */
    fun sizeBefore(source: ByteSource, endOffset: Long): Long {
        if (endOffset < FOOTER_SIZE) return 0
        val footer = source.read(endOffset - FOOTER_SIZE, FOOTER_SIZE)
        if (footer.size < FOOTER_SIZE || String(footer, 0, 8, Charsets.ISO_8859_1) != "APETAGEX") return 0
        val tagSize = le32(footer, 12).toLong() and 0xFFFFFFFFL // inkl. Footer, ohne Header
        val flags = le32(footer, 20)
        val hasHeader = (flags.toLong() and 0x80000000L) != 0L
        val total = tagSize + if (hasHeader) FOOTER_SIZE else 0
        return if (total in FOOTER_SIZE..endOffset) total else 0
    }

    private fun le32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
}
