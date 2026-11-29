package io.github.mario2712.dropcrate.data.dropbox

import io.github.mario2712.dropcrate.data.tags.ByteSource

/**
 * [ByteSource] für entfernte Dateien: lädt per HTTP-Range in festen Blöcken nach und merkt sich diese.
 * So genügen für die Tag-Analyse einer MP3 meist 2–3 Anfragen statt eines Volldownloads (DBX-02).
 */
class RangeByteSource(
    override val size: Long,
    private val blockSize: Int = DEFAULT_BLOCK_SIZE,
    private val maxCachedBlocks: Int = 16,
    /** Lädt [length] Bytes ab [start] (darf am Dateiende weniger liefern). */
    private val fetch: (start: Long, length: Int) -> ByteArray,
) : ByteSource {

    private val blocks = object : LinkedHashMap<Long, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?) = size > maxCachedBlocks
    }

    var requestCount = 0
        private set

    override fun read(position: Long, length: Int): ByteArray {
        if (position < 0 || position >= size || length <= 0) return ByteArray(0)
        val end = minOf(size, position + length)
        val out = ByteArray((end - position).toInt())
        var pos = position
        while (pos < end) {
            val index = pos / blockSize
            val block = block(index)
            val blockStart = index * blockSize
            val offset = (pos - blockStart).toInt()
            if (offset >= block.size) break
            val n = minOf(block.size - offset, (end - pos).toInt())
            System.arraycopy(block, offset, out, (pos - position).toInt(), n)
            pos += n
        }
        return if (pos == end) out else out.copyOf((pos - position).toInt())
    }

    private fun block(index: Long): ByteArray = blocks.getOrPut(index) {
        val start = index * blockSize
        val len = minOf(blockSize.toLong(), size - start).toInt()
        requestCount++
        val bytes = fetch(start, len)
        // Unvollständige Antworten nie still akzeptieren – sonst würde eine Datei „leer“ indexiert.
        if (bytes.size < len) throw java.io.IOException("Unvollständige Antwort: ${bytes.size} statt $len Bytes ab $start")
        if (bytes.size > len) bytes.copyOf(len) else bytes
    }

    companion object {
        const val DEFAULT_BLOCK_SIZE = 256 * 1024
    }
}
