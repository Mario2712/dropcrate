package io.github.mario2712.dropcrate.data.tags

import java.io.ByteArrayOutputStream

/**
 * Schreibt ID3v2.4-Tags (UTF-8). Text-Frames mit mehreren Werten werden null-separiert geschrieben;
 * Dropcrate selbst übergibt Mehrfachwerte aber normalisiert als ein Wert "A; B" (TAG-04), weil das
 * von praktisch allen Playern (auch Musicolet) gelesen wird.
 */
object Id3v2Writer {

    const val DEFAULT_PADDING = 2048

    /** Frames, die es in v2.4 nicht mehr gibt (Jahr steht in TDRC). */
    val OBSOLETE_IN_V24 = setOf("TYER", "TDAT", "TIME", "TRDA", "TSIZ", "TORY", "EQUA", "RVAD")

    fun buildTag(frames: List<Id3Frame>, padding: Int = DEFAULT_PADDING): ByteArray {
        val body = ByteArrayOutputStream()
        for (frame in frames) encodeFrame(frame)?.let(body::write)
        repeat(padding.coerceAtLeast(0)) { body.write(0) }
        val bytes = body.toByteArray()
        val header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0) + synchsafe(bytes.size)
        return header + bytes
    }

    /** Kodiert einen Frame inkl. 10-Byte-Header, oder null, wenn er nicht als v2.4-Frame schreibbar ist. */
    fun encodeFrame(frame: Id3Frame): ByteArray? {
        if (frame.id.length != 4 || frame.id in OBSOLETE_IN_V24) return null
        val data = when (frame) {
            is Id3Frame.Text -> {
                val values = frame.values.filter { it.isNotEmpty() }
                if (values.isEmpty()) return null
                byteArrayOf(UTF8) + joinUtf8(values)
            }
            is Id3Frame.UserText -> byteArrayOf(UTF8) + utf8(frame.description) + ZERO + joinUtf8(frame.values)
            is Id3Frame.LanguageText -> {
                val lang = frame.language.padEnd(3, ' ').take(3).toByteArray(Charsets.ISO_8859_1)
                byteArrayOf(UTF8) + lang + utf8(frame.description) + ZERO + utf8(frame.text)
            }
            is Id3Frame.Picture -> byteArrayOf(UTF8) + frame.mimeType.toByteArray(Charsets.ISO_8859_1) + ZERO +
                byteArrayOf(frame.pictureType.toByte()) + utf8(frame.description) + ZERO + frame.data
            is Id3Frame.Unknown -> frame.data
        }
        val header = frame.id.toByteArray(Charsets.ISO_8859_1) + synchsafe(data.size) + byteArrayOf(0, 0)
        return header + data
    }

    private const val UTF8: Byte = 3
    private val ZERO = byteArrayOf(0)

    private fun utf8(s: String) = s.toByteArray(Charsets.UTF_8)

    private fun joinUtf8(values: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        values.forEachIndexed { i, v -> if (i > 0) out.write(0); out.write(utf8(v)) }
        return out.toByteArray()
    }

    fun synchsafe(n: Int): ByteArray = byteArrayOf(
        ((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(),
        ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte(),
    )
}
