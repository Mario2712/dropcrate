package io.github.mario2712.dropcrate.data.dropbox

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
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
     * Lädt eine lokale Datei nach [dropboxPath] hoch (nur neu anlegen, nie überschreiben). [root] begrenzt den
     * erlaubten Zielbereich (Schreibschutz DBX-09).
     */
    fun uploadNew(file: File, dropboxPath: String, root: String) {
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
        }
    }
}

/** JSON für den Header „Dropbox-API-Arg“: Nicht-ASCII-Zeichen müssen als \u-Escapes kodiert werden. */
object DropboxApiArg {
    fun of(vararg pairs: Pair<String, Any>): String = pairs.joinToString(",", "{", "}") { (k, v) ->
        "\"" + escape(k) + "\":" + when (v) {
            is Boolean, is Number -> v.toString()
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
