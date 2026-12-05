package io.github.mario2712.dropcrate.data.dropbox

import com.dropbox.core.RateLimitException
import com.dropbox.core.v2.DbxClientV2
import com.dropbox.core.v2.files.FileMetadata
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.library.DiscoveredFile
import io.github.mario2712.dropcrate.data.library.IndexResult
import io.github.mario2712.dropcrate.data.library.LibraryIndexer
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

sealed interface DropboxSyncState {
    data object Idle : DropboxSyncState
    data object NotConnected : DropboxSyncState
    data object Listing : DropboxSyncState
    data class Indexing(val done: Int, val total: Int, val stats: String = "") : DropboxSyncState
    data class Finished(val files: Int, val result: IndexResult, val finishedAt: Long, val stats: String = "") : DropboxSyncState
    data class Failed(val message: String) : DropboxSyncState
}

/**
 * Indexiert den Dropbox-Musikordner (DBX-02/DBX-07): listet alle MP3-Dateien rekursiv auf und analysiert
 * neue bzw. geänderte (andere Revision) Dateien per HTTP-Range, ohne sie vollständig herunterzuladen.
 */
class DropboxSync(
    private val auth: DropboxAuth,
    @Suppress("unused") private val links: DropboxLinks,
    private val indexer: LibraryIndexer,
    private val settings: LibrarySettings,
    private val scanner: LibraryScanner,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow<DropboxSyncState>(DropboxSyncState.Idle)
    val state: StateFlow<DropboxSyncState> = _state.asStateFlow()
    private var job: Job? = null

    /** Diagnose-Zähler des laufenden Syncs (Anfragen, Dauer, Wiederholungen). */
    private val stats = SyncStats()

    /** Gemeinsame Pause aller Downloads, wenn Dropbox „zu viele Anfragen“ meldet. */
    @Volatile private var pausedUntil = 0L

    /** Startet den Sync als Hintergrundauftrag (läuft auch weiter, wenn die App nicht sichtbar ist). */
    fun sync(): Job? {
        val starter = backgroundStarter
        if (starter != null) {
            starter()
            return null
        }
        if (job?.isActive == true) return job
        job = scope.launch { runSync() }
        return job
    }

    /** Wird vom Hintergrundauftrag gesetzt (WorkManager), damit [sync] dorthin delegiert. */
    var backgroundStarter: (() -> Unit)? = null

    val isRunning: Boolean get() = _state.value is DropboxSyncState.Listing || _state.value is DropboxSyncState.Indexing

    /** Erlaubt die Netzwerk-Matrix gerade einen Sync? (wird von der App gesetzt) */
    var networkGate: () -> Boolean = { true }

    /** Der eigentliche Sync (blockiert bis zum Ende). */
    suspend fun runSync() {
        run {
            if (!networkGate()) {
                _state.value = DropboxSyncState.Failed("Sync im aktuellen Netz nicht erlaubt (Einstellungen → Netzwerk-Regeln)")
                return
            }
            val client = auth.client()
            if (client == null) {
                _state.value = DropboxSyncState.NotConnected
                return
            }
            stats.reset()
            try {
                _state.value = DropboxSyncState.Listing
                val root = settings.currentDropboxRoot()
                unsupportedDropbox.clear()
                val files = listAudioFiles(client, root)
                val result = indexer.indexSource(
                    source = FileSource.DROPBOX,
                    discovered = files,
                    splitter = scanner.splitter(),
                    open = { file -> rangeSource(client, file) },
                    onProgress = { done, total -> _state.value = DropboxSyncState.Indexing(done, total, stats.summary()) },
                    parallelism = PARALLELISM,
                )
                settings.setSkipped(
                    "DROPBOX",
                    io.github.mario2712.dropcrate.data.library.SkippedList(unsupportedDropbox.sorted(), result.failedPaths),
                )
                _state.value = DropboxSyncState.Finished(files.size, result, System.currentTimeMillis(), stats.summary())
            } catch (e: Exception) {
                _state.value = DropboxSyncState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Beim Auflisten gefundene Audiodateien in anderen Formaten. */
    private val unsupportedDropbox = mutableListOf<String>()

    private fun listAudioFiles(client: DbxClientV2, root: String): List<DiscoveredFile> {
        val normalized = DropboxPaths.normalizeRoot(root)
        val out = mutableListOf<DiscoveredFile>()
        var result = withRetry { client.files().listFolderBuilder(normalized).withRecursive(true).withLimit(2000L).start() }
        while (true) {
            for (entry in result.entries) {
                val f = entry as? FileMetadata ?: continue
                if (!DropboxPaths.isAudioFile(f.name)) {
                    if (io.github.mario2712.dropcrate.data.library.SkippedFiles.isUnsupportedAudio(f.name)) {
                        DropboxPaths.relativePath(normalized, f.pathLower ?: continue, f.pathDisplay ?: continue)?.let { unsupportedDropbox += it }
                    }
                    continue
                }
                val rel = DropboxPaths.relativePath(normalized, f.pathLower ?: continue, f.pathDisplay ?: continue) ?: continue
                out += DiscoveredFile(
                    relativePath = rel,
                    size = f.size,
                    mtime = f.serverModified.time,
                    dropboxId = f.id,
                    rev = f.rev,
                    contentHash = f.contentHash,
                )
            }
            if (!result.hasMore) break
            val cursor = result.cursor
            result = withRetry { client.files().listFolderContinue(cursor) }
        }
        return out.sortedBy { it.relativePath }
    }

    /**
     * Teil-Downloads direkt über den offiziellen Download-Endpunkt mit Range-Header (eine Anfrage pro Block,
     * kein temporärer Link nötig). Der Range-Download des SDK lieferte in der Praxis leere Daten.
     */
    @Suppress("UNUSED_PARAMETER")
    /** Lesezugriff auf eine Dropbox-Datei per Range (z. B. Tags im Tag-Editor anzeigen). Blockierend. */
    fun openRemote(dropboxId: String, size: Long): RangeByteSource =
        RangeByteSource(size) { start, length -> downloadRange(dropboxId, start, length) }

    private fun rangeSource(client: DbxClientV2, file: DiscoveredFile): RangeByteSource {
        val id = file.dropboxId ?: error("Dropbox-ID fehlt")
        return RangeByteSource(file.size) { start, length -> downloadRange(id, start, length) }
    }

    private fun downloadRange(id: String, start: Long, length: Int): ByteArray {
        var attempt = 0
        var forceRefresh = false
        while (true) {
            attempt++
            val wait = pausedUntil - System.currentTimeMillis()
            if (wait > 0) Thread.sleep(wait)
            val startedAt = System.currentTimeMillis()
            val result = runCatching {
                val request = Request.Builder()
                    .url("https://content.dropboxapi.com/2/files/download")
                    .header("Authorization", "Bearer " + auth.accessToken(forceRefresh))
                    .header("Dropbox-API-Arg", "{\"path\": \"" + id.replace("\"", "") + "\"}")
                    .header("Range", "bytes=$start-${start + length - 1}")
                    .post(ByteArray(0).toRequestBody(null))
                    .build()
                http.newCall(request).execute().use { response ->
                    when (response.code) {
                        206 -> RangeOutcome.Data(response.body.bytes())
                        200 -> RangeOutcome.Data(response.body.byteStream().use { it.skipNBytes(start); it.readNBytes(length) })
                        401 -> RangeOutcome.Retry(0, refresh = true, reason = "HTTP 401")
                        429, 500, 502, 503, 504 -> RangeOutcome.Retry(
                            response.header("Retry-After")?.toLongOrNull()?.times(1000) ?: 0, refresh = false, reason = "HTTP ${response.code}",
                        )
                        else -> RangeOutcome.Fail("HTTP ${response.code}: ${response.body.string().take(200)}")
                    }
                }
            }.getOrElse { e -> RangeOutcome.Retry(0, refresh = false, reason = e.message ?: e.javaClass.simpleName) }

            stats.request(System.currentTimeMillis() - startedAt)
            when (result) {
                is RangeOutcome.Data -> { stats.bytes(result.bytes.size); return result.bytes }
                is RangeOutcome.Fail -> throw java.io.IOException(result.reason)
                is RangeOutcome.Retry -> {
                    if (attempt >= MAX_ATTEMPTS) throw java.io.IOException("${result.reason} (nach $attempt Versuchen)")
                    forceRefresh = result.refresh
                    val backoff = maxOf(result.waitMs, 1_000L shl (attempt - 1)).coerceAtMost(300_000)
                    stats.retry(result.reason + if (result.waitMs > 0) ", Wartezeit ${result.waitMs / 1000} s" else "")
                    if (result.waitMs > 0) pausedUntil = maxOf(pausedUntil, System.currentTimeMillis() + backoff)
                    Thread.sleep(backoff)
                }
            }
        }
    }

    private sealed interface RangeOutcome {
        class Data(val bytes: ByteArray) : RangeOutcome
        class Retry(val waitMs: Long, val refresh: Boolean, val reason: String) : RangeOutcome
        class Fail(val reason: String) : RangeOutcome
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    companion object {
        const val PARALLELISM = 8
        const val MAX_ATTEMPTS = 6

        /** Wiederholt bei Rate-Limit (HTTP 429) nach der von Dropbox genannten Wartezeit (DBX-08). */
        fun <T> withRetry(attempts: Int = 5, block: () -> T): T {
            var last: Exception? = null
            repeat(attempts) {
                try {
                    return block()
                } catch (e: RateLimitException) {
                    last = e
                    Thread.sleep(e.backoffMillis.coerceIn(500, 30_000))
                }
            }
            throw last ?: IllegalStateException("Fehlgeschlagen")
        }
    }
}

/** Zähler für die Diagnose-Anzeige während des Syncs. */
class SyncStats {
    private val requests = java.util.concurrent.atomic.AtomicInteger()
    private val retries = java.util.concurrent.atomic.AtomicInteger()
    private val totalMs = java.util.concurrent.atomic.AtomicLong()
    private val totalBytes = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var lastRetry: String? = null

    fun reset() { requests.set(0); retries.set(0); totalMs.set(0); totalBytes.set(0); lastRetry = null }
    fun request(ms: Long) { requests.incrementAndGet(); totalMs.addAndGet(ms) }
    fun bytes(n: Int) { totalBytes.addAndGet(n.toLong()) }
    fun retry(reason: String) { retries.incrementAndGet(); lastRetry = reason }

    fun summary(): String {
        val r = requests.get()
        if (r == 0) return ""
        return buildString {
            append("$r Anfragen, Ø ${totalMs.get() / r} ms, ${totalBytes.get() / 1_048_576} MB")
            val n = retries.get()
            if (n > 0) append(", $n Wiederholungen (zuletzt: $lastRetry)")
        }
    }
}
