package io.github.mario2712.dropcrate.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import io.github.mario2712.dropcrate.BuildConfig
import io.github.mario2712.dropcrate.data.dropbox.DropboxLinks
import io.github.mario2712.dropcrate.data.dropbox.DropboxUris
import java.io.File

/**
 * Streaming-Infrastruktur (DBX-03/DBX-04): Dropbox-URIs werden über einen LRU-Cache mit stabilen Schlüsseln
 * (Datei-ID + Revision) und temporäre Links gestreamt; lokale Dateien laufen direkt, ohne Cache.
 */
@OptIn(markerClass = [UnstableApi::class])
class StreamingCache(context: Context, maxBytes: Long, private val links: DropboxLinks) {

    val cache = SimpleCache(
        File(context.cacheDir, "stream-cache"),
        LeastRecentlyUsedCacheEvictor(maxBytes),
        StandaloneDatabaseProvider(context),
    )

    private val appContext = context.applicationContext

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("Dropcrate/${BuildConfig.VERSION_NAME}")
        .setAllowCrossProtocolRedirects(true)

    /** Darf gerade über das Netz geladen werden (Netzwerk-Matrix)? Bereits gecachte Teile spielen trotzdem. */
    @Volatile var networkAllowed: () -> Boolean = { true }

    private val resolvingFactory = ResolvingDataSource.Factory(httpFactory) { spec ->
        val id = DropboxUris.idOf(spec.uri) ?: return@Factory spec
        if (!networkAllowed()) throw java.io.IOException("Streamen im aktuellen Netz nicht erlaubt")
        spec.withUri(Uri.parse(links.link(id, spec.uri.getQueryParameter("rev"))))
    }

    val dropboxFactory: CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setCacheKeyFactory { spec -> DropboxUris.cacheKey(spec.uri) ?: spec.uri.toString() }
        .setUpstreamDataSourceFactory(resolvingFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Factory für den Player: wählt je nach URI-Schema lokal oder Dropbox (mit Cache). */
    val playerFactory: DataSource.Factory = DataSource.Factory {
        RoutingDataSource(DefaultDataSource.Factory(appContext).createDataSource(), dropboxFactory.createDataSource())
    }

    /** Lädt eine Dropbox-Datei vollständig in den Cache (Vorausladen, DBX-05). Blockierend. */
    fun precache(uri: Uri, isCancelled: () -> Boolean) {
        if (DropboxUris.idOf(uri) == null) return
        val writer = CacheWriter(dropboxFactory.createDataSource(), DataSpec(uri), null) { _, _, _ -> }
        val watcher = Thread {
            while (!Thread.currentThread().isInterrupted) {
                if (isCancelled()) { writer.cancel(); break }
                try { Thread.sleep(250) } catch (_: InterruptedException) { break }
            }
        }
        watcher.start()
        try {
            writer.cache()
        } finally {
            watcher.interrupt()
        }
    }

    fun usedBytes(): Long = cache.cacheSpace

    fun clear() {
        cache.keys.toList().forEach { cache.removeResource(it) }
    }

    /** Ist eine Dropbox-Datei vollständig im Cache? */
    fun isFullyCached(uri: Uri, size: Long): Boolean {
        val key = DropboxUris.cacheKey(uri) ?: return false
        return size > 0 && cache.isCached(key, 0, size)
    }
}

/** Leitet je nach Schema an lokale bzw. Dropbox-Quelle weiter. */
@OptIn(markerClass = [UnstableApi::class])
private class RoutingDataSource(private val local: DataSource, private val remote: DataSource) : DataSource {
    private var current: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        local.addTransferListener(transferListener)
        remote.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val ds = if (dataSpec.uri.scheme == DropboxUris.SCHEME) remote else local
        current = ds
        return ds.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = current!!.read(buffer, offset, length)

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        current?.close()
        current = null
    }
}
