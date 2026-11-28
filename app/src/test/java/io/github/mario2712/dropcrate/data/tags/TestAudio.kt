package io.github.mario2712.dropcrate.data.tags

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

/** Hilfsfunktionen zum Erzeugen synthetischer ID3-Tags und MP3-Frames für Tests. */
object TestAudio {

    // ---------- Encoding ----------

    fun latin1(s: String) = s.toByteArray(Charsets.ISO_8859_1)
    fun utf8(s: String) = s.toByteArray(Charsets.UTF_8)
    fun utf16Bom(s: String) = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + s.toByteArray(Charsets.UTF_16LE)
    fun utf16Be(s: String) = s.toByteArray(Charsets.UTF_16BE)

    fun encode(s: String, encoding: Int): ByteArray = when (encoding) {
        0 -> latin1(s)
        1 -> utf16Bom(s)
        2 -> utf16Be(s)
        else -> utf8(s)
    }

    fun terminator(encoding: Int) = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)

    /** Inhalt eines Textframes mit (ggf. mehreren, null-separierten) Werten. */
    fun textFrameData(encoding: Int, vararg values: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encoding)
        values.forEachIndexed { i, v ->
            if (i > 0) out.write(terminator(encoding))
            out.write(encode(v, encoding))
        }
        return out.toByteArray()
    }

    fun txxxData(description: String, value: String, encoding: Int = 3): ByteArray =
        byteArrayOf(encoding.toByte()) + encode(description, encoding) + terminator(encoding) + encode(value, encoding)

    fun langTextData(text: String, description: String = "", language: String = "eng", encoding: Int = 3): ByteArray =
        byteArrayOf(encoding.toByte()) + latin1(language) + encode(description, encoding) + terminator(encoding) + encode(text, encoding)

    fun apicData(data: ByteArray, type: Int = 3, mime: String = "image/jpeg", description: String = "", encoding: Int = 0): ByteArray =
        byteArrayOf(encoding.toByte()) + latin1(mime) + byteArrayOf(0) + byteArrayOf(type.toByte()) +
            encode(description, encoding) + terminator(encoding) + data

    // ---------- Größen ----------

    fun synchsafe(n: Int) = byteArrayOf(
        ((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(),
        ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte(),
    )

    fun int32(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())

    fun unsynchronise(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (i in data.indices) {
            out.write(data[i].toInt())
            val next = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else -1
            if (data[i] == 0xFF.toByte() && (next == -1 || next == 0 || (next and 0xE0) == 0xE0)) out.write(0)
        }
        return out.toByteArray()
    }

    fun deflate(data: ByteArray): ByteArray {
        val d = Deflater()
        d.setInput(data)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    // ---------- Frames & Tags ----------

    class Frame(val id: String, val data: ByteArray, val flags: Int = 0)

    /** Frame für v2.3 (Größe normal) oder v2.4 (Größe synchsafe). */
    fun frameBytes(version: Int, frame: Frame): ByteArray {
        val size = if (version == 4) synchsafe(frame.data.size) else int32(frame.data.size)
        return latin1(frame.id) + size + byteArrayOf((frame.flags shr 8).toByte(), frame.flags.toByte()) + frame.data
    }

    fun frameBytesV22(id: String, data: ByteArray): ByteArray =
        latin1(id) + byteArrayOf((data.size shr 16).toByte(), (data.size shr 8).toByte(), data.size.toByte()) + data

    fun tag(
        version: Int,
        frames: List<Frame>,
        padding: Int = 0,
        flags: Int = 0,
        extendedHeader: ByteArray? = null,
        unsyncWholeBody: Boolean = false,
        footer: Boolean = false,
    ): ByteArray {
        var body = (extendedHeader ?: ByteArray(0)) + frames.fold(ByteArray(0)) { acc, f -> acc + frameBytes(version, f) } + ByteArray(padding)
        if (unsyncWholeBody) body = unsynchronise(body)
        return tagFromBody(version, body, flags, footer)
    }

    fun tagFromBody(version: Int, body: ByteArray, flags: Int = 0, footer: Boolean = false): ByteArray {
        val header = latin1("ID3") + byteArrayOf(version.toByte(), 0, flags.toByte()) + synchsafe(body.size)
        val foot = if (footer) latin1("3DI") + byteArrayOf(version.toByte(), 0, flags.toByte()) + synchsafe(body.size) else ByteArray(0)
        return header + body + foot
    }

    fun id3v1(
        title: String = "", artist: String = "", album: String = "", year: String = "",
        comment: String = "", track: Int? = null, genre: Int = 255,
    ): ByteArray {
        val b = ByteArray(128)
        latin1("TAG").copyInto(b, 0)
        fun put(s: String, offset: Int, len: Int) = latin1(s).copyOf(len).copyInto(b, offset)
        put(title, 3, 30); put(artist, 33, 30); put(album, 63, 30); put(year, 93, 4)
        if (track != null) { put(comment, 97, 28); b[125] = 0; b[126] = track.toByte() } else put(comment, 97, 30)
        b[127] = genre.toByte()
        return b
    }

    // ---------- MPEG ----------

    /** MPEG-1 Layer III, 44,1 kHz, Stereo. bitrateIndex 9 = 128 kbit/s. Frame-Länge 417 Bytes (ohne Padding). */
    fun mpegFrame(bitrateIndex: Int = 9, fill: Byte = 0x55, mono: Boolean = false): ByteArray {
        val h = MpegFrameHeader.parse(header(bitrateIndex, mono), 0)!!
        val frame = ByteArray(h.frameLength) { fill }
        header(bitrateIndex, mono).copyInto(frame, 0)
        return frame
    }

    fun header(bitrateIndex: Int = 9, mono: Boolean = false): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xFB.toByte(), ((bitrateIndex shl 4) or (0 shl 2)).toByte(), (if (mono) 0xC4 else 0x44).toByte(),
    )

    /** Erster Frame mit Xing-Header (VBR) bzw. Info-Header (CBR). */
    fun xingFrame(frames: Int, bytes: Int, tag: String = "Xing", bitrateIndex: Int = 9): ByteArray {
        val frame = mpegFrame(bitrateIndex, fill = 0)
        val o = 4 + 32
        (latin1(tag) + int32(0x3) + int32(frames) + int32(bytes)).copyInto(frame, o)
        return frame
    }

    /** Folge von [count] CBR-Frames mit unterscheidbarem Inhalt. */
    fun audioStream(count: Int, seed: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        repeat(count) { out.write(mpegFrame(fill = ((it * 31 + seed) and 0x7F).toByte())) }
        return out.toByteArray()
    }
}
