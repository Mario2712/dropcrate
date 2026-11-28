package io.github.mario2712.dropcrate.data.dropbox

import java.util.concurrent.ConcurrentHashMap

/** Temporäre Download-Links (4 h gültig) für das Streaming, mit Zwischenspeicher (DBX-03). */
class DropboxLinks(private val auth: DropboxAuth, private val clock: () -> Long = System::currentTimeMillis) {

    private data class Entry(val url: String, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    /** Liefert einen gültigen Link für die Datei-ID (blockierend; nur im Hintergrund aufrufen). */
    fun link(dropboxId: String): String {
        cache[dropboxId]?.takeIf { it.expiresAt > clock() }?.let { return it.url }
        val client = auth.client() ?: throw IllegalStateException("Dropbox nicht verbunden")
        val url = DropboxSync.withRetry { client.files().getTemporaryLink(dropboxId).link }
        cache[dropboxId] = Entry(url, clock() + VALIDITY_MS)
        return url
    }

    companion object {
        /** Etwas unter den 4 h von Dropbox, damit ein Link nicht mitten im Song abläuft. */
        const val VALIDITY_MS = 3L * 60 * 60 * 1000
    }
}
