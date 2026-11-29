package io.github.mario2712.dropcrate.data.dropbox

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Dropbox-„content_hash“ (offizielles Verfahren): SHA-256 jedes 4-MiB-Blocks, die Block-Hashes
 * aneinandergehängt und davon erneut SHA-256, als Hex. Damit lässt sich ohne Download prüfen,
 * ob eine lokale Datei mit der Dropbox-Kopie identisch ist (LIB-11).
 */
object DropboxContentHash {
    const val BLOCK_SIZE = 4 * 1024 * 1024

    fun of(file: File): String = file.inputStream().use { of(it) }

    fun of(input: InputStream): String {
        val overall = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BLOCK_SIZE)
        while (true) {
            var filled = 0
            while (filled < BLOCK_SIZE) {
                val n = input.read(buffer, filled, BLOCK_SIZE - filled)
                if (n < 0) break
                filled += n
            }
            if (filled == 0) break
            val block = MessageDigest.getInstance("SHA-256")
            block.update(buffer, 0, filled)
            overall.update(block.digest())
            if (filled < BLOCK_SIZE) break
        }
        return overall.digest().joinToString("") { "%02x".format(it) }
    }
}
