package io.github.mario2712.dropcrate.data.tags

/** Technische Eigenschaften des MP3-Audiostroms. */
data class AudioProperties(
    val durationMs: Long,
    /** Durchschnittliche Bitrate in kbit/s. */
    val bitrateKbps: Int,
    val sampleRate: Int,
    val channels: Int,
    val isVbr: Boolean,
    /** Offset des ersten gültigen MPEG-Frames. */
    val audioStart: Long,
    /** Ende des Audiobereichs (exklusiv), d. h. vor APE/ID3v1-Tags. */
    val audioEnd: Long,
)

/** Kopf eines MPEG-Audio-Frames. */
data class MpegFrameHeader(
    /** 1 = MPEG-1, 2 = MPEG-2, 25 = MPEG-2.5 */
    val version: Int,
    val layer: Int,
    val bitrateKbps: Int,
    val sampleRate: Int,
    val padding: Boolean,
    val channelMode: Int,
) {
    val channels: Int get() = if (channelMode == 3) 1 else 2

    val samplesPerFrame: Int
        get() = when (layer) {
            1 -> 384
            2 -> 1152
            else -> if (version == 1) 1152 else 576
        }

    val frameLength: Int
        get() {
            val pad = if (padding) 1 else 0
            return when (layer) {
                1 -> (12 * bitrateKbps * 1000 / sampleRate + pad) * 4
                2 -> 144 * bitrateKbps * 1000 / sampleRate + pad
                else -> (if (version == 1) 144 else 72) * bitrateKbps * 1000 / sampleRate + pad
            }
        }

    /** Offset des Xing/Info-Headers relativ zum Frame-Anfang (nur Layer III). */
    val xingOffset: Int
        get() = 4 + if (version == 1) (if (channels == 1) 17 else 32) else (if (channels == 1) 9 else 17)

    companion object {
        private val BITRATES_V1 = arrayOf(
            intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448, -1),
            intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, -1),
            intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, -1),
        )
        private val BITRATES_V2 = arrayOf(
            intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256, -1),
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, -1),
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, -1),
        )
        private val SAMPLE_RATES = mapOf(
            1 to intArrayOf(44100, 48000, 32000),
            2 to intArrayOf(22050, 24000, 16000),
            25 to intArrayOf(11025, 12000, 8000),
        )

        /** Dekodiert 4 Header-Bytes ab [o] oder liefert null, wenn kein gültiger Frame-Header vorliegt. */
        fun parse(b: ByteArray, o: Int): MpegFrameHeader? {
            if (o + 4 > b.size) return null
            val b0 = b[o].toInt() and 0xFF
            val b1 = b[o + 1].toInt() and 0xFF
            val b2 = b[o + 2].toInt() and 0xFF
            val b3 = b[o + 3].toInt() and 0xFF
            if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null
            val version = when ((b1 shr 3) and 0x3) { 0 -> 25; 2 -> 2; 3 -> 1; else -> return null }
            val layer = when ((b1 shr 1) and 0x3) { 1 -> 3; 2 -> 2; 3 -> 1; else -> return null }
            val bitrateIndex = (b2 shr 4) and 0xF
            val sampleIndex = (b2 shr 2) and 0x3
            if (bitrateIndex == 0 || bitrateIndex == 15 || sampleIndex == 3) return null
            val table = if (version == 1) BITRATES_V1 else BITRATES_V2
            val bitrate = table[layer - 1][bitrateIndex]
            val sampleRate = SAMPLE_RATES.getValue(version)[sampleIndex]
            val padding = ((b2 shr 1) and 0x1) == 1
            val channelMode = (b3 shr 6) and 0x3
            return MpegFrameHeader(version, layer, bitrate, sampleRate, padding, channelMode)
        }
    }
}

object Mp3AudioReader {

    private const val SCAN_LIMIT = 256 * 1024

    /**
     * Ermittelt Dauer, Bitrate etc. [tagEnd] ist das Ende des ID3v2-Tags (0, wenn keiner vorhanden).
     * Liefert null, wenn kein MPEG-Audio gefunden wird.
     */
    fun read(source: ByteSource, tagEnd: Long): AudioProperties? {
        var audioEnd = source.size
        if (audioEnd >= Id3v1Reader.SIZE && Id3v1Reader.parse(source.read(audioEnd - Id3v1Reader.SIZE, Id3v1Reader.SIZE)) != null) {
            audioEnd -= Id3v1Reader.SIZE
        }
        audioEnd -= ApeTagLocator.sizeBefore(source, audioEnd)

        val window = source.read(tagEnd, minOf(SCAN_LIMIT.toLong(), audioEnd - tagEnd).toInt().coerceAtLeast(0))
        val (offsetInWindow, header) = findFirstFrame(window) ?: return null
        val audioStart = tagEnd + offsetInWindow

        val frameBytes = source.read(audioStart, maxOf(header.frameLength, 200))
        val xing = readXing(frameBytes, header) ?: readVbri(frameBytes)
        val audioBytes = (audioEnd - audioStart).coerceAtLeast(0)

        val durationMs: Long
        val bitrate: Int
        if (xing?.frames != null && xing.frames > 0) {
            durationMs = xing.frames.toLong() * header.samplesPerFrame * 1000L / header.sampleRate
            val bytes = xing.bytes ?: audioBytes
            bitrate = if (durationMs > 0) (bytes * 8 / durationMs).toInt() else header.bitrateKbps
        } else {
            bitrate = header.bitrateKbps
            durationMs = if (bitrate > 0) audioBytes * 8 / bitrate else 0
        }
        return AudioProperties(
            durationMs = durationMs,
            bitrateKbps = bitrate,
            sampleRate = header.sampleRate,
            channels = header.channels,
            isVbr = xing?.isVbr ?: false,
            audioStart = audioStart,
            audioEnd = audioEnd,
        )
    }

    /** Sucht den ersten Frame-Header, dem ein weiterer gültiger Header folgt (vermeidet Fehltreffer in Junk-Daten). */
    internal fun findFirstFrame(b: ByteArray): Pair<Int, MpegFrameHeader>? {
        var i = 0
        while (i + 4 <= b.size) {
            val h = MpegFrameHeader.parse(b, i)
            if (h != null) {
                val next = i + h.frameLength
                val confirmed = when {
                    next + 4 <= b.size -> MpegFrameHeader.parse(b, next)?.let { it.version == h.version && it.layer == h.layer } == true
                    else -> next >= b.size // Datei endet nach genau einem Frame / Fenster zu klein
                }
                if (confirmed) return i to h
            }
            i++
        }
        return null
    }

    private data class VbrInfo(val frames: Int?, val bytes: Long?, val isVbr: Boolean)

    private fun readXing(frame: ByteArray, h: MpegFrameHeader): VbrInfo? {
        if (h.layer != 3) return null
        val o = h.xingOffset
        if (o + 8 > frame.size) return null
        val tag = String(frame, o, 4, Charsets.ISO_8859_1)
        if (tag != "Xing" && tag != "Info") return null
        val flags = Id3v2Reader.int32(frame, o + 4)
        var p = o + 8
        var frames: Int? = null
        var bytes: Long? = null
        if (flags and 0x1 != 0 && p + 4 <= frame.size) { frames = Id3v2Reader.int32(frame, p); p += 4 }
        if (flags and 0x2 != 0 && p + 4 <= frame.size) { bytes = Id3v2Reader.int32(frame, p).toLong() and 0xFFFFFFFFL }
        return VbrInfo(frames, bytes, isVbr = tag == "Xing")
    }

    private fun readVbri(frame: ByteArray): VbrInfo? {
        val o = 4 + 32
        if (o + 18 > frame.size || String(frame, o, 4, Charsets.ISO_8859_1) != "VBRI") return null
        val bytes = Id3v2Reader.int32(frame, o + 10).toLong() and 0xFFFFFFFFL
        val frames = Id3v2Reader.int32(frame, o + 14)
        return VbrInfo(frames, bytes, isVbr = true)
    }
}
