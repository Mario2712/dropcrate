package io.github.mario2712.dropcrate.data.dropbox

import io.github.mario2712.dropcrate.data.tags.ByteSource
import java.io.IOException

/**
 * [ByteSource] für entfernte Dateien mit möglichst wenigen HTTP-Range-Anfragen (DBX-02):
 * - der Dateianfang wird einmal großzügig geladen ([initialFetch], enthält meist Tag, Cover und Audio-Probe),
 * - das Dateiende (ID3v1/APE-Prüfung) nur in einem kleinen Stück ([tailBytes]),
 * - alle übrigen Lesezugriffe in Blöcken von mindestens [blockSize].
 * Für die Tag-Analyse einer MP3 genügen so typischerweise 2 Anfragen.
 */
class RangeByteSource(
    override val size: Long,
    private val blockSize: Int = DEFAULT_BLOCK_SIZE,
    private val initialFetch: Int = DEFAULT_INITIAL_FETCH,
    private val tailBytes: Int = DEFAULT_TAIL_BYTES,
    private val maxRegions: Int = 8,
    /** Lädt [length] Bytes ab [start] (darf mehr liefern; weniger führt zu einem Fehler). */
    private val fetch: (start: Long, length: Int) -> ByteArray,
) : ByteSource {

    private class Region(val start: Long, val bytes: ByteArray) {
        val end: Long get() = start + bytes.size
    }

    private val regions = ArrayDeque<Region>()

    var requestCount = 0
        private set

    override fun read(position: Long, length: Int): ByteArray {
        if (position < 0 || position >= size || length <= 0) return ByteArray(0)
        val end = minOf(size, position + length)
        val out = ByteArray((end - position).toInt())
        var pos = position
        while (pos < end) {
            val region = regions.firstOrNull { pos >= it.start && pos < it.end } ?: load(pos, end)
            val n = minOf(region.end, end) - pos
            System.arraycopy(region.bytes, (pos - region.start).toInt(), out, (pos - position).toInt(), n.toInt())
            pos += n
        }
        return out
    }

    private fun load(pos: Long, wantedEnd: Long): Region {
        val (start, endExclusive) = when {
            pos < initialFetch -> 0L to minOf(size, maxOf(initialFetch.toLong(), wantedEnd))
            pos >= size - tailBytes -> maxOf(0L, size - tailBytes) to size
            else -> pos to minOf(size, maxOf(pos + blockSize, wantedEnd))
        }
        val len = (endExclusive - start).toInt()
        requestCount++
        val bytes = fetch(start, len)
        // Unvollständige Antworten nie still akzeptieren – sonst würde eine Datei „leer“ indexiert.
        if (bytes.size < len) throw IOException("Unvollständige Antwort: ${bytes.size} statt $len Bytes ab $start")
        val region = Region(start, if (bytes.size > len) bytes.copyOf(len) else bytes)
        regions.addFirst(region)
        while (regions.size > maxRegions) regions.removeLast()
        return region
    }

    companion object {
        const val DEFAULT_BLOCK_SIZE = 256 * 1024
        const val DEFAULT_INITIAL_FETCH = 640 * 1024
        const val DEFAULT_TAIL_BYTES = 8 * 1024
    }
}
