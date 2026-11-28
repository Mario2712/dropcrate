package io.github.mario2712.dropcrate.data.tags

import java.io.File
import java.io.RandomAccessFile

/**
 * Wahlfreier Lesezugriff auf eine Datei, unabhängig davon, ob sie lokal liegt,
 * im Speicher (Tests) oder später teilweise per HTTP-Range aus der Dropbox geladen wird.
 */
interface ByteSource : AutoCloseable {
    /** Gesamtgröße in Bytes. */
    val size: Long

    /**
     * Liest bis zu [length] Bytes ab [position]. Liefert weniger Bytes, wenn das Dateiende erreicht ist,
     * und ein leeres Array, wenn [position] außerhalb liegt.
     */
    fun read(position: Long, length: Int): ByteArray

    override fun close() {}
}

class ByteArraySource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()

    override fun read(position: Long, length: Int): ByteArray {
        if (position < 0 || position >= bytes.size || length <= 0) return ByteArray(0)
        val end = minOf(bytes.size.toLong(), position + length).toInt()
        return bytes.copyOfRange(position.toInt(), end)
    }
}

class FileByteSource(file: File) : ByteSource {
    private val raf = RandomAccessFile(file, "r")
    override val size: Long = raf.length()

    override fun read(position: Long, length: Int): ByteArray {
        if (position < 0 || position >= size || length <= 0) return ByteArray(0)
        val toRead = minOf(size - position, length.toLong()).toInt()
        val buffer = ByteArray(toRead)
        raf.seek(position)
        raf.readFully(buffer)
        return buffer
    }

    override fun close() = raf.close()
}
