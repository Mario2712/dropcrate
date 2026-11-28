package io.github.mario2712.dropcrate.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mario2712.dropcrate.data.db.AlbumRow
import io.github.mario2712.dropcrate.data.db.BrowseDao
import io.github.mario2712.dropcrate.data.db.FileSource
import io.github.mario2712.dropcrate.data.db.FolderSongRow
import io.github.mario2712.dropcrate.data.db.NamedCountRow
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.SongRow
import io.github.mario2712.dropcrate.data.library.CoverStore
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.library.ScanState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val browse: BrowseDao,
    private val scanner: LibraryScanner,
    private val settings: LibrarySettings,
    private val coverStore: CoverStore,
) : ViewModel() {

    val scanState: StateFlow<ScanState> = scanner.state

    val songCount: StateFlow<Int> = browse.observeAvailableSongCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val folderSongs: StateFlow<List<FolderSongRow>> =
        browse.observeFolderSongs(FileSource.LOCAL).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val albums: StateFlow<List<AlbumRow>> = browse.observeAlbums().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val genres: StateFlow<List<NamedCountRow>> = browse.observeGenres().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val collections: StateFlow<List<NamedCountRow>> =
        browse.observeCollections().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val localRoot: StateFlow<String> = settings.localRoot.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val separators: StateFlow<List<String>> = settings.separators.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val maxQueues: StateFlow<Int> = settings.maxQueues.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_MAX_QUEUES)
    val queueCleanupDays: StateFlow<Int> =
        settings.queueCleanupDays.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_QUEUE_CLEANUP_DAYS)

    fun setMaxQueues(input: String) {
        input.trim().toIntOrNull()?.let { viewModelScope.launch { settings.setMaxQueues(it) } }
    }

    fun setQueueCleanupDays(input: String) {
        input.trim().toIntOrNull()?.let { viewModelScope.launch { settings.setQueueCleanupDays(it) } }
    }

    private val _exceptions = MutableStateFlow<List<String>>(emptyList())
    val exceptions: StateFlow<List<String>> = _exceptions.asStateFlow()

    init {
        viewModelScope.launch { _exceptions.value = scanner.exceptions() }
    }

    fun persons(role: PersonRole): Flow<List<NamedCountRow>> = browse.observePersons(role)
    fun songsOfAlbum(albumId: Long): Flow<List<SongRow>> = browse.observeSongsOfAlbum(albumId)
    fun songsOfPerson(personId: Long, role: PersonRole): Flow<List<SongRow>> = browse.observeSongsOfPerson(personId, role)
    fun albumsOfPerson(personId: Long, role: PersonRole): Flow<List<AlbumRow>> = browse.observeAlbumsOfPerson(personId, role)
    fun songsOfGenre(genreId: Long): Flow<List<SongRow>> = browse.observeSongsOfGenre(genreId)
    fun songsOfCollection(collectionId: Long): Flow<List<SongRow>> = browse.observeSongsOfCollection(collectionId)
    fun albumsOfCollection(collectionId: Long): Flow<List<AlbumRow>> = browse.observeAlbumsOfCollection(collectionId)

    fun coverFile(key: String?): File? = key?.let { coverStore.fileFor(it) }

    /** Startet einen Scan, sofern die Berechtigung vorhanden ist (sonst wird PermissionMissing gemeldet). */
    fun scan() {
        scanner.scanLocal()
    }

    fun setLocalRoot(path: String) {
        viewModelScope.launch {
            settings.setLocalRoot(path)
            scanner.scanLocal()
        }
    }

    fun setSeparators(input: String) {
        viewModelScope.launch {
            settings.setSeparators(LibrarySettings.parseUserInput(input))
            scanner.resplit()
        }
    }

    fun addException(value: String) {
        if (value.isBlank()) return
        viewModelScope.launch {
            scanner.addException(value)
            _exceptions.value = scanner.exceptions()
            scanner.resplit()
        }
    }

    fun removeException(value: String) {
        viewModelScope.launch {
            scanner.removeException(value)
            _exceptions.value = scanner.exceptions()
            scanner.resplit()
        }
    }
}
