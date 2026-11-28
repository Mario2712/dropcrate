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

sealed interface DropboxSyncState {
    data object Idle : DropboxSyncState
    data object NotConnected : DropboxSyncState
    data object Listing : DropboxSyncState
    data class Indexing(val done: Int, val total: Int) : DropboxSyncState
    data class Finished(val files: Int, val result: IndexResult, val finishedAt: Long) : DropboxSyncState
    data class Failed(val message: String) : DropboxSyncState
}

/**
 * Indexiert den Dropbox-Musikordner (DBX-02/DBX-07): listet alle MP3-Dateien rekursiv auf und analysiert
 * neue bzw. geänderte (andere Revision) Dateien per HTTP-Range, ohne sie vollständig herunterzuladen.
 */
class DropboxSync(
    private val auth: DropboxAuth,
    private val indexer: LibraryIndexer,
    private val settings: LibrarySettings,
    private val scanner: LibraryScanner,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow<DropboxSyncState>(DropboxSyncState.Idle)
    val state: StateFlow<DropboxSyncState> = _state.asStateFlow()
    private var job: Job? = null

    fun sync(): Job? {
        if (job?.isActive == true) return job
        job = scope.launch {
            val client = auth.client()
            if (client == null) {
                _state.value = DropboxSyncState.NotConnected
                return@launch
            }
            try {
                _state.value = DropboxSyncState.Listing
                val root = settings.currentDropboxRoot()
                val files = listAudioFiles(client, root)
                val result = indexer.indexSource(
                    source = FileSource.DROPBOX,
                    discovered = files,
                    splitter = scanner.splitter(),
                    open = { file -> rangeSource(client, file) },
                    onProgress = { done, total -> _state.value = DropboxSyncState.Indexing(done, total) },
                    parallelism = PARALLELISM,
                )
                _state.value = DropboxSyncState.Finished(files.size, result, System.currentTimeMillis())
            } catch (e: Exception) {
                _state.value = DropboxSyncState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        return job
    }

    private fun listAudioFiles(client: DbxClientV2, root: String): List<DiscoveredFile> {
        val normalized = DropboxPaths.normalizeRoot(root)
        val out = mutableListOf<DiscoveredFile>()
        var result = withRetry { client.files().listFolderBuilder(normalized).withRecursive(true).withLimit(2000L).start() }
        while (true) {
            for (entry in result.entries) {
                val f = entry as? FileMetadata ?: continue
                if (!DropboxPaths.isAudioFile(f.name)) continue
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

    private fun rangeSource(client: DbxClientV2, file: DiscoveredFile): RangeByteSource {
        val path = file.dropboxId ?: error("Dropbox-ID fehlt")
        return RangeByteSource(file.size) { start, length ->
            withRetry {
                client.files().downloadBuilder(path).range(start, length.toLong()).start().use { it.inputStream.readBytes() }
            }
        }
    }

    companion object {
        const val PARALLELISM = 6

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
