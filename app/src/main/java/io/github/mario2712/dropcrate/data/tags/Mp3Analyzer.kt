package io.github.mario2712.dropcrate.data.tags

import java.security.MessageDigest

/** Ergebnis der Analyse einer MP3-Datei. */
data class Mp3Analysis(
    val tags: TrackTags,
    val audio: AudioProperties?,
    /** Fingerabdruck der reinen Audiodaten (unabhängig von Tags), siehe Spezifikation Kap. 4.2. */
    val audioFingerprint: String?,
    /** Größe des ID3v2-Tags am Dateianfang (0, wenn keiner vorhanden). */
    val id3v2Size: Int,
    val id3v2Version: Int?,
)

object Mp3Analyzer {

    /** Anzahl Audio-Bytes, über die der Fingerabdruck gebildet wird. */
    const val FINGERPRINT_BYTES = 256 * 1024

    fun analyze(source: ByteSource): Mp3Analysis {
        val v2 = runCatching { Id3v2Reader.read(source) }.getOrNull()
        val tagEnd = (v2?.totalSize ?: 0).toLong().coerceAtMost(source.size)
        val v1 = runCatching { Id3v1Reader.read(source) }.getOrNull()
        val audio = runCatching { Mp3AudioReader.read(source, tagEnd) }.getOrNull()
        val tags = TrackTags.from(v2, v1)
        val fingerprint = audio?.let { fingerprint(source, it.audioStart, it.audioEnd) }
        val finalAudio = if (audio != null && audio.durationMs <= 0 && tags.lengthMs != null) {
            audio.copy(durationMs = tags.lengthMs)
        } else audio
        return Mp3Analysis(tags, finalAudio, fingerprint, tagEnd.toInt(), v2?.majorVersion)
    }

    /**
     * SHA-1 über die ersten [FINGERPRINT_BYTES] des Audiobereichs plus dessen Länge.
     * Ändert sich nicht, wenn nur Tags (ID3v2, ID3v1, APE) bearbeitet werden.
     */
    fun fingerprint(source: ByteSource, audioStart: Long, audioEnd: Long): String? {
        val length = audioEnd - audioStart
        if (length <= 0) return null
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(source.read(audioStart, minOf(length, FINGERPRINT_BYTES.toLong()).toInt()))
        for (shift in 56 downTo 0 step 8) digest.update(((length shr shift) and 0xFF).toByte())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
