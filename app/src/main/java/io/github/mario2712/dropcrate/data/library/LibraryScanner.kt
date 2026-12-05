package io.github.mario2712.dropcrate.data.library

import android.os.Environment
import io.github.mario2712.dropcrate.data.db.DropcrateDatabase
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.SplitExceptionEntity
import io.github.mario2712.dropcrate.data.tags.FileByteSource
import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int) : ScanState
    data class Finished(val result: IndexResult, val finishedAt: Long) : ScanState
    data class Failed(val message: String) : ScanState
    data object PermissionMissing : ScanState
    data class RootMissing(val path: String) : ScanState
}

/** Startet Scans des lokalen Musikordners und stellt den Fortschritt als [StateFlow] bereit. */
class LibraryScanner(
    private val db: DropcrateDatabase,
    private val indexer: LibraryIndexer,
    private val settings: LibrarySettings,
    private val hasStoragePermission: () -> Boolean = { Environment.isExternalStorageManager() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private var job: Job? = null

    /** Startet einen Scan, falls nicht bereits einer läuft. */
    fun scanLocal(): Job? {
        if (job?.isActive == true) return job
        job = scope.launch {
            if (!hasStoragePermission()) {
                _state.value = ScanState.PermissionMissing
                return@launch
            }
            val rootPath = settings.currentLocalRoot()
            val root = File(rootPath)
            if (!root.isDirectory) {
                _state.value = ScanState.RootMissing(rootPath)
                return@launch
            }
            try {
                _state.value = ScanState.Running(0, 0)
                // Ein Durchlauf: MP3s für die Bibliothek, andere Audioformate für „Nicht verarbeitete Dateien“
                val walk = LocalFileWalker.scan(root)
                val files = walk.mp3
                val result = indexer.indexSource(
                    source = FileSource.LOCAL,
                    discovered = files,
                    splitter = currentSplitter(),
                    open = { FileByteSource(File(root, it.relativePath)) },
                    onProgress = { done, total -> _state.value = ScanState.Running(done, total) },
                )
                settings.setSkipped("LOCAL", SkippedList(walk.unsupported, result.failedPaths))
                _state.value = ScanState.Finished(result, System.currentTimeMillis())
            } catch (e: Exception) {
                _state.value = ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        return job
    }

    /** Teilt nach Änderung von Trennzeichen oder Ausnahmen alle Songs neu auf. */
    fun resplit(): Job = scope.launch { indexer.resplitAll(currentSplitter()) }

    suspend fun addException(value: String) {
        db.indexDao().insertSplitException(SplitExceptionEntity(value.trim()))
    }

    suspend fun removeException(value: String) {
        db.indexDao().deleteSplitException(value)
    }

    suspend fun exceptions(): List<String> = db.indexDao().splitExceptions()

    /** Aktueller Splitter mit den Trennzeichen und Ausnahmen des Benutzers. */
    suspend fun splitter() = currentSplitter()

    private suspend fun currentSplitter() =
        MultiValueSplitter(settings.currentSeparators(), db.indexDao().splitExceptions())
}
