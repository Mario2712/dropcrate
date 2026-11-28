package io.github.mario2712.dropcrate.data.lookup

import io.github.mario2712.dropcrate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Minimaler HTTP-Zugriff (austauschbar für Tests). */
interface HttpFetcher {
    suspend fun text(url: String): String
    suspend fun bytes(url: String, maxBytes: Long = 15L * 1024 * 1024): ByteArray
}

class OkHttpFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) : HttpFetcher {

    override suspend fun text(url: String): String = withContext(Dispatchers.IO) {
        execute(url) { it.string() }
    }

    override suspend fun bytes(url: String, maxBytes: Long): ByteArray = withContext(Dispatchers.IO) {
        execute(url) { body ->
            if (body.contentLength() > maxBytes) throw IOException("Datei zu groß")
            body.bytes()
        }
    }

    private fun <T> execute(url: String, read: (okhttp3.ResponseBody) -> T): T {
        // Bewusst generischer User-Agent ohne persönliche Daten (MusicBrainz verlangt einen aussagekräftigen Client-Namen).
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Accept", "application/json, image/*").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return read(response.body)
        }
    }

    companion object {
        val USER_AGENT = "Dropcrate/${BuildConfig.VERSION_NAME} (Android music player)"
    }
}
