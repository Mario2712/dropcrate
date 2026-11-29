package io.github.mario2712.dropcrate.data.library

import java.io.File
import java.security.MessageDigest

/** Ablage extrahierter Cover-Bilder; gleiche Bilder (z. B. alle Songs eines Albums) werden nur einmal gespeichert. */
interface CoverStore {
    /** Speichert das Bild und liefert seinen Schlüssel (Hash), oder null bei Fehler. */
    fun save(data: ByteArray): String?

    fun fileFor(key: String): File?
}

class FileCoverStore(private val directory: File) : CoverStore {

    override fun save(data: ByteArray): String? = runCatching {
        if (data.isEmpty()) return null
        val key = sha1(data)
        val target = File(directory, "$key.img")
        if (!target.exists()) {
            directory.mkdirs()
            val tmp = File(directory, "$key.tmp")
            tmp.writeBytes(data)
            if (!tmp.renameTo(target)) tmp.delete()
        }
        key
    }.getOrNull()

    /** Bekannte Cover im Speicher, damit Listen beim Scrollen nicht für jede Zeile das Dateisystem abfragen. */
    private val known = java.util.concurrent.ConcurrentHashMap<String, File>()

    override fun fileFor(key: String): File? =
        known[key] ?: File(directory, "$key.img").takeIf { it.exists() }?.also { known[key] = it }

    companion object {
        fun sha1(data: ByteArray): String =
            MessageDigest.getInstance("SHA-1").digest(data).joinToString("") { "%02x".format(it) }
    }
}
