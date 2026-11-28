package io.github.mario2712.dropcrate.data.tags

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.Inflater

/**
 * Liest ID3v2.2, v2.3 und v2.4 Tags (MP3).
 *
 * Unterstützt: Unsynchronisation (Tag- und Frame-Ebene), Extended Header, Footer,
 * komprimierte Frames (zlib), Data-Length-Indicator, alle vier Text-Encodings
 * und Null-separierte Mehrfachwerte. Verschlüsselte Frames werden übersprungen.
 */
object Id3v2Reader {

    const val HEADER_SIZE = 10

    /**
     * Ermittelt aus den ersten 10 Bytes die Gesamtgröße des Tags (inkl. Header/Footer)
     * oder null, wenn dort kein ID3v2-Tag beginnt. So kann der Aufrufer genau so viele Bytes nachladen.
     */
    fun totalTagSize(header: ByteArray): Int? {
        if (header.size < HEADER_SIZE) return null
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return null
        val major = header[3].toInt() and 0xFF
        if (major !in 2..4) return null
        if ((header[4].toInt() and 0xFF) == 0xFF) return null
        for (i in 6..9) if ((header[i].toInt() and 0x80) != 0) return null
        val flags = header[5].toInt() and 0xFF
        val bodySize = synchsafe(header, 6)
        val footer = if (major == 4 && (flags and 0x10) != 0) HEADER_SIZE else 0
        return HEADER_SIZE + bodySize + footer
    }

    /** Liest den Tag am Anfang der Quelle, oder null, wenn keiner vorhanden ist. */
    fun read(source: ByteSource): Id3v2Tag? {
        val header = source.read(0, HEADER_SIZE)
        val total = totalTagSize(header) ?: return null
        val bytes = source.read(0, total)
        return parse(bytes)
    }

    /** Parst einen vollständigen Tag (beginnend mit "ID3"). Fehlerhafte Frames werden übersprungen. */
    fun parse(bytes: ByteArray): Id3v2Tag? {
        val total = totalTagSize(bytes) ?: return null
        val major = bytes[3].toInt() and 0xFF
        val flags = bytes[5].toInt() and 0xFF
        val bodySize = synchsafe(bytes, 6)
        val bodyEnd = minOf(HEADER_SIZE + bodySize, bytes.size)
        var body = bytes.copyOfRange(HEADER_SIZE, bodyEnd)

        val tagUnsync = (flags and 0x80) != 0
        // In v2.2 und v2.3 gilt die Unsynchronisation für den gesamten Tag-Inhalt.
        if (tagUnsync && major < 4) body = removeUnsynchronisation(body)
        // v2.2 mit Kompressions-Flag ist nicht definiert → ignorieren.
        if (major == 2 && (flags and 0x40) != 0) return Id3v2Tag(major, total, emptyList())

        var pos = 0
        if (major >= 3 && (flags and 0x40) != 0 && body.size >= 4) {
            pos = if (major == 3) {
                4 + int32(body, 0) // v2.3: Größe ohne das Größenfeld selbst
            } else {
                synchsafe(body, 0) // v2.4: Größe inkl. Größenfeld
            }
            if (pos < 0 || pos > body.size) pos = body.size
        }

        val frames = mutableListOf<Id3Frame>()
        val frameHeaderSize = if (major == 2) 6 else 10
        while (pos + frameHeaderSize <= body.size) {
            if (body[pos].toInt() == 0) break // Padding
            val idLength = if (major == 2) 3 else 4
            val rawId = String(body, pos, idLength, Charsets.ISO_8859_1)
            if (!rawId.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val size: Int
            var frameFlags = 0
            if (major == 2) {
                size = ((body[pos + 3].toInt() and 0xFF) shl 16) or
                    ((body[pos + 4].toInt() and 0xFF) shl 8) or
                    (body[pos + 5].toInt() and 0xFF)
            } else {
                size = if (major == 4) synchsafeOrPlain(body, pos + 4, pos + 10 + int32(body, pos + 4)) else int32(body, pos + 4)
                frameFlags = ((body[pos + 8].toInt() and 0xFF) shl 8) or (body[pos + 9].toInt() and 0xFF)
            }
            val dataStart = pos + frameHeaderSize
            if (size <= 0 || dataStart + size > body.size) break
            var data = body.copyOfRange(dataStart, dataStart + size)
            pos = dataStart + size

            val id = if (major == 2) V22_TO_V23[rawId] ?: rawId else rawId
            data = decodeFrameFlags(major, frameFlags, tagUnsync, data) ?: continue
            runCatching { parseFrame(id, data, major) }.getOrNull()?.let(frames::add)
        }
        return Id3v2Tag(major, total, frames)
    }

    /**
     * Manche Programme schreiben in v2.4 die Frame-Größe fälschlich nicht synchsafe (wie in v2.3).
     * Heuristik: Ist die synchsafe-Interpretation offensichtlich falsch (nächster Frame ungültig),
     * die normale Interpretation aber plausibel, wird diese verwendet.
     */
    private fun synchsafeOrPlain(body: ByteArray, sizeOffset: Int, plainNext: Int): Int {
        val safe = synchsafe(body, sizeOffset)
        val plain = int32(body, sizeOffset)
        if (safe == plain) return safe
        val safeNext = sizeOffset + 6 + safe
        fun validAt(p: Int): Boolean {
            if (p == body.size) return true
            if (p > body.size) return false
            if (body[p].toInt() == 0) return true
            if (p + 4 > body.size) return false
            return (0 until 4).all { val c = body[p + it].toInt().toChar(); c in 'A'..'Z' || c in '0'..'9' }
        }
        return if (!validAt(safeNext) && validAt(plainNext)) plain else safe
    }

    /** Wertet die Frame-Flags aus; null = Frame überspringen (z. B. verschlüsselt). */
    private fun decodeFrameFlags(major: Int, flags: Int, tagUnsync: Boolean, input: ByteArray): ByteArray? {
        var data = input
        when (major) {
            3 -> {
                val compressed = (flags and 0x0080) != 0
                val encrypted = (flags and 0x0040) != 0
                val grouped = (flags and 0x0020) != 0
                if (encrypted) return null
                var offset = 0
                if (compressed) offset += 4 // dekomprimierte Größe
                if (grouped) offset += 1
                if (offset > data.size) return null
                data = data.copyOfRange(offset, data.size)
                if (compressed) data = inflate(data) ?: return null
            }
            4 -> {
                val grouped = (flags and 0x0040) != 0
                val compressed = (flags and 0x0008) != 0
                val encrypted = (flags and 0x0004) != 0
                val unsync = (flags and 0x0002) != 0 || tagUnsync
                val dataLengthIndicator = (flags and 0x0001) != 0
                if (encrypted) return null
                var offset = 0
                if (grouped) offset += 1
                if (dataLengthIndicator) offset += 4
                if (offset > data.size) return null
                data = data.copyOfRange(offset, data.size)
                if (unsync) data = removeUnsynchronisation(data)
                if (compressed) data = inflate(data) ?: return null
            }
        }
        return data
    }

    private fun parseFrame(id: String, data: ByteArray, major: Int): Id3Frame? {
        if (data.isEmpty()) return null
        return when {
            id == "TXXX" -> {
                val enc = data[0].toInt() and 0xFF
                val parts = decodeStrings(data, 1, enc)
                Id3Frame.UserText(parts.firstOrNull().orEmpty(), parts.drop(1).ifEmpty { listOf("") })
            }
            id.startsWith("T") -> {
                val enc = data[0].toInt() and 0xFF
                Id3Frame.Text(id, decodeStrings(data, 1, enc).filter { it.isNotEmpty() })
            }
            id == "COMM" || id == "USLT" -> {
                if (data.size < 4) return null
                val enc = data[0].toInt() and 0xFF
                val language = String(data, 1, 3, Charsets.ISO_8859_1)
                val (description, next) = readTerminated(data, 4, enc)
                val text = decodeString(data, next, data.size, enc)
                Id3Frame.LanguageText(id, language, description, text)
            }
            id == "APIC" && major == 2 -> {
                // v2.2 "PIC": Encoding, 3 Byte Bildformat, Bildtyp, Beschreibung, Daten
                if (data.size < 6) return null
                val enc = data[0].toInt() and 0xFF
                val format = String(data, 1, 3, Charsets.ISO_8859_1).uppercase()
                val type = data[4].toInt() and 0xFF
                val (description, next) = readTerminated(data, 5, enc)
                val mime = when (format) { "PNG" -> "image/png"; else -> "image/jpeg" }
                Id3Frame.Picture(mime, type, description, data.copyOfRange(next, data.size))
            }
            id == "APIC" -> {
                val enc = data[0].toInt() and 0xFF
                val (mime, afterMime) = readTerminated(data, 1, 0)
                if (afterMime >= data.size) return null
                val type = data[afterMime].toInt() and 0xFF
                val (description, next) = readTerminated(data, afterMime + 1, enc)
                Id3Frame.Picture(mime.ifBlank { "image/jpeg" }, type, description, data.copyOfRange(minOf(next, data.size), data.size))
            }
            else -> Id3Frame.Unknown(id, data)
        }
    }

    // ---------- Text-Dekodierung ----------

    internal fun charsetFor(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16 // mit BOM
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun terminatorWidth(encoding: Int) = if (encoding == 1 || encoding == 2) 2 else 1

    /** Liest einen nullterminierten String ab [start]; liefert Text und Position nach dem Terminator. */
    private fun readTerminated(data: ByteArray, start: Int, encoding: Int): Pair<String, Int> {
        val end = findTerminator(data, start, encoding)
        val text = decodeString(data, start, end, encoding)
        val next = if (end >= data.size) data.size else end + terminatorWidth(encoding)
        return text to next
    }

    private fun findTerminator(data: ByteArray, start: Int, encoding: Int): Int {
        val width = terminatorWidth(encoding)
        var i = start
        while (i + width <= data.size) {
            if (width == 1) {
                if (data[i].toInt() == 0) return i
                i++
            } else {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i
                i += 2
            }
        }
        return data.size
    }

    /** Dekodiert alle (null-separierten) Strings ab [start]. */
    private fun decodeStrings(data: ByteArray, start: Int, encoding: Int): List<String> {
        val result = mutableListOf<String>()
        var pos = start
        while (pos < data.size) {
            val end = findTerminator(data, pos, encoding)
            result += decodeString(data, pos, end, encoding)
            if (end >= data.size) break
            pos = end + terminatorWidth(encoding)
        }
        // Abschließende leere Einträge (durch Terminator am Ende) entfernen
        while (result.size > 1 && result.last().isEmpty()) result.removeAt(result.lastIndex)
        return result
    }

    private fun decodeString(data: ByteArray, start: Int, end: Int, encoding: Int): String {
        if (start >= end) return ""
        val slice = data.copyOfRange(start, end)
        val text = if (encoding == 1) {
            // UTF-16 mit BOM; fehlt das BOM, wird Little Endian angenommen (häufigster Fall in der Praxis)
            when {
                slice.size >= 2 && slice[0] == 0xFF.toByte() && slice[1] == 0xFE.toByte() ->
                    String(slice, 2, slice.size - 2, Charsets.UTF_16LE)
                slice.size >= 2 && slice[0] == 0xFE.toByte() && slice[1] == 0xFF.toByte() ->
                    String(slice, 2, slice.size - 2, Charsets.UTF_16BE)
                else -> String(slice, Charsets.UTF_16LE)
            }
        } else {
            String(slice, charsetFor(encoding))
        }
        return text.trimEnd('\u0000').removePrefix("\uFEFF")
    }

    // ---------- Hilfsfunktionen ----------

    internal fun synchsafe(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    internal fun int32(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    /** Entfernt die ID3-Unsynchronisation: jedes 0xFF 0x00 wird zu 0xFF. */
    internal fun removeUnsynchronisation(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i]
            out.write(b.toInt())
            if (b == 0xFF.toByte() && i + 1 < data.size && data[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream(data.size * 2)
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val n = inflater.inflate(buffer)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buffer, 0, n)
        }
        inflater.end()
        out.toByteArray()
    }.getOrNull()

    /** Abbildung der dreistelligen v2.2-Frame-IDs auf die vierstelligen v2.3/v2.4-IDs. */
    private val V22_TO_V23 = mapOf(
        "TT1" to "TIT1", "TT2" to "TIT2", "TT3" to "TIT3",
        "TP1" to "TPE1", "TP2" to "TPE2", "TP3" to "TPE3", "TP4" to "TPE4",
        "TCM" to "TCOM", "TXT" to "TEXT", "TAL" to "TALB", "TCO" to "TCON",
        "TRK" to "TRCK", "TPA" to "TPOS", "TYE" to "TYER", "TDA" to "TDAT",
        "TOR" to "TORY", "TLE" to "TLEN", "TSS" to "TSSE", "TXX" to "TXXX",
        "TS2" to "TSO2", "TSA" to "TSOA", "TSP" to "TSOP", "TST" to "TSOT", "TSC" to "TSOC",
        "COM" to "COMM", "ULT" to "USLT", "PIC" to "APIC",
    )
}
