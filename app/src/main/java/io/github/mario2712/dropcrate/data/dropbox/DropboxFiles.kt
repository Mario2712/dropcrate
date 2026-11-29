package io.github.mario2712.dropcrate.data.dropbox

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Ganze Dateien zwischen Dropbox und Handy übertragen (LIB-08, LIB-12). Alle Methoden blockieren. */
class DropboxFiles(private val auth: DropboxAuth) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    /**
     * Lädt eine Datei vollständig nach [target] herunter – über eine temporäre Datei im Zielordner, die erst
     * nach erfolgreicher Prüfung (Größe, ggf. Content-Hash) umbenannt wird. Bestehende Dateien werden nie überschrieben.
     */
    fun download(dropboxId: String, expectedSize: Long, expectedHash: String?, target: File) {
        if (target.exists()) throw IOException("Datei existiert bereits: ${target.name}")
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.dropcrate-tmp")
        try {
            val request = Request.Builder()
                .url("https://content.dropboxapi.com/2/files/download")
                .header("Authorization", "Bearer " + auth.accessToken())
                .header("Dropbox-API-Arg", DropboxApiArg.of("path" to dropboxId))
                .post(ByteArray(0).toRequestBody(null))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} beim Herunterladen")
                tmp.outputStream().use { out -> response.body.byteStream().copyTo(out); out.fd.sync() }
            }
            if (tmp.length() != expectedSize) throw IOException("Größe stimmt nicht (${tmp.length()} statt $expectedSize)")
            if (expectedHash != null && DropboxContentHash.of(tmp) != expectedHash) throw IOException("Prüfsumme stimmt nicht")
            if (!tmp.renameTo(target)) throw IOException("Datei konnte nicht gespeichert werden")
        } finally {
            tmp.delete()
        }
    }

    /**
     * Lädt die aktuelle Version vollständig nach [target] (wird überschrieben) und liefert deren Metadaten
     * (Revision, Prüfsumme). Die Prüfsumme der Datei wird verifiziert.
     */
    fun downloadLatest(dropboxId: String, target: File): UploadedFile {
        target.parentFile?.mkdirs()
        val request = Request.Builder()
            .url("https://content.dropboxapi.com/2/files/download")
            .header("Authorization", "Bearer " + auth.accessToken())
            .header("Dropbox-API-Arg", DropboxApiArg.of("path" to dropboxId))
            .post(ByteArray(0).toRequestBody(null))
            .build()
        val meta = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} beim Herunterladen")
            val result = response.header("Dropbox-API-Result") ?: throw IOException("Antwort ohne Metadaten")
            target.outputStream().use { out -> response.body.byteStream().copyTo(out); out.fd.sync() }
            UploadedFile.parse(result)
        }
        if (meta.contentHash != null && DropboxContentHash.of(target) != meta.contentHash) throw IOException("Prüfsumme des Downloads stimmt nicht")
        return meta
    }

    /**
     * Ersetzt eine bestehende Dropbox-Datei (EDT-05). Mit [rev] nur, wenn die Datei seither nicht verändert wurde –
     * sonst [ConflictException]. Ohne [rev] wird überschrieben.
     */
    fun uploadReplace(file: File, dropboxPath: String, root: String, rev: String?): UploadedFile {
        if (!DropboxPaths.isWriteAllowed(dropboxPath, root)) throw IOException("Ziel außerhalb des Dropbox-Musikordners: $dropboxPath")
        if (file.length() > 150L * 1024 * 1024) throw IOException("Datei größer als 150 MB")
        val mode = if (rev != null) DropboxApiArg.Raw("{\".tag\":\"update\",\"update\":\"" + DropboxApiArg.escape(rev) + "\"}") else "overwrite"
        val request = Request.Builder()
            .url("https://content.dropboxapi.com/2/files/upload")
            .header("Authorization", "Bearer " + auth.accessToken())
            .header(
                "Dropbox-API-Arg",
                DropboxApiArg.of("path" to dropboxPath, "mode" to mode, "autorename" to false, "mute" to true, "strict_conflict" to true),
            )
            .post(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (response.code == 409) throw ConflictException("Die Dropbox-Datei wurde inzwischen verändert")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} beim Hochladen: ${body.take(200)}")
            return UploadedFile.parse(body)
        }
    }

    /**
     * Lädt eine lokale Datei nach [dropboxPath] hoch (nur neu anlegen, nie überschreiben). [root] begrenzt den
     * erlaubten Zielbereich (Schreibschutz DBX-09).
     */
    fun uploadNew(file: File, dropboxPath: String, root: String): UploadedFile {
        if (!DropboxPaths.isWriteAllowed(dropboxPath, root)) throw IOException("Ziel außerhalb des Dropbox-Musikordners: $dropboxPath")
        if (file.length() > 150L * 1024 * 1024) throw IOException("Datei größer als 150 MB")
        val request = Request.Builder()
            .url("https://content.dropboxapi.com/2/files/upload")
            .header("Authorization", "Bearer " + auth.accessToken())
            .header("Dropbox-API-Arg", DropboxApiArg.of("path" to dropboxPath, "mode" to "add", "autorename" to false, "mute" to true))
            .post(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 409) throw IOException("In der Dropbox existiert bereits eine Datei an diesem Ort")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} beim Hochladen: ${response.body.string().take(200)}")
            return UploadedFile.parse(response.body.string())
        }
    }
}

/** Die Dropbox-Datei wurde seit der bekannten Revision verändert (Konflikt, EDT-07). */
class ConflictException(message: String) : IOException(message)

/** JSON für den Header „Dropbox-API-Arg“: Nicht-ASCII-Zeichen müssen als \u-Escapes kodiert werden. */
object DropboxApiArg {
    /** Bereits fertiges (ASCII-)JSON, z. B. ein verschachteltes Objekt. */
    class Raw(val json: String)

    fun of(vararg pairs: Pair<String, Any>): String = pairs.joinToString(",", "{", "}") { (k, v) ->
        "\"" + escape(k) + "\":" + when (v) {
            is Boolean, is Number -> v.toString()
            is Raw -> v.json
            else -> "\"" + escape(v.toString()) + "\""
        }
    }

    fun escape(s: String): String = buildString {
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c.code < 0x20 || c.code > 0x7E -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
    }
}

/** Metadaten der hochgeladenen Datei aus der Antwort von /2/files/upload. */
data class UploadedFile(
    val id: String,
    val rev: String,
    val contentHash: String?,
    val size: Long,
    val pathLower: String,
    val pathDisplay: String,
    val serverModified: Long,
) {
    companion object {
        fun parse(body: String): UploadedFile {
            val o = Json.parseToJsonElement(body).jsonObject
            fun str(k: String) = o[k]?.jsonPrimitive?.contentOrNull
            return UploadedFile(
                id = str("id") ?: throw IOException("Antwort ohne Datei-ID"),
                rev = str("rev") ?: throw IOException("Antwort ohne Revision"),
                contentHash = str("content_hash"),
                size = str("size")?.toLongOrNull() ?: 0L,
                pathLower = str("path_lower") ?: "",
                pathDisplay = str("path_display") ?: "",
                serverModified = str("server_modified")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                    ?: System.currentTimeMillis(),
            )
        }
    }
}
