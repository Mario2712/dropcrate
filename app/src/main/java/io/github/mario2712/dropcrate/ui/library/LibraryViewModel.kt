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
import io.github.mario2712.dropcrate.data.dropbox.DropboxAccount
import io.github.mario2712.dropcrate.data.dropbox.DropboxAuth
import io.github.mario2712.dropcrate.data.dropbox.DropboxSync
import io.github.mario2712.dropcrate.data.dropbox.DropboxSyncState
import io.github.mario2712.dropcrate.playback.StreamingCache
import io.github.mario2712.dropcrate.util.LikePattern
import io.github.mario2712.dropcrate.data.db.PlaylistEntryRow
import io.github.mario2712.dropcrate.data.db.PlaylistRow
import io.github.mario2712.dropcrate.data.playlist.AddResult
import io.github.mario2712.dropcrate.data.playlist.PlaylistRepository
import io.github.mario2712.dropcrate.data.library.CoverStore
import io.github.mario2712.dropcrate.data.library.LibraryScanner
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import io.github.mario2712.dropcrate.data.library.ScanState
import kotlinx.coroutines.flow.Flow
import io.github.mario2712.dropcrate.data.db.TransferCounts
import io.github.mario2712.dropcrate.data.db.TransferType
import io.github.mario2712.dropcrate.data.dropbox.TransferRepository
import io.github.mario2712.dropcrate.data.network.Decision
import io.github.mario2712.dropcrate.data.network.NetAction
import io.github.mario2712.dropcrate.data.network.NetPermissions
import io.github.mario2712.dropcrate.data.network.NetworkClass
import io.github.mario2712.dropcrate.data.network.NetworkMonitor
import io.github.mario2712.dropcrate.data.network.NetworkPolicy
import io.github.mario2712.dropcrate.data.network.NetworkSettings
import io.github.mario2712.dropcrate.data.network.SourceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val db: io.github.mario2712.dropcrate.data.db.DropcrateDatabase,
    private val browse: BrowseDao,
    private val scanner: LibraryScanner,
    private val settings: LibrarySettings,
    private val coverStore: CoverStore,
    private val playlists: PlaylistRepository,
    private val dropboxAuth: DropboxAuth,
    private val dropboxSync: DropboxSync,
    private val streaming: StreamingCache,
    private val networkSettings: NetworkSettings,
    private val network: NetworkMonitor,
    private val transfers: TransferRepository,
    private val outbox: io.github.mario2712.dropcrate.data.tagedit.TagOutbox,
    private val backups: io.github.mario2712.dropcrate.data.backup.BackupRepository,
    private val dropboxBackups: io.github.mario2712.dropcrate.data.backup.DropboxBackups,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {

    // ---------- Kompilationen ----------

    val compilations: StateFlow<io.github.mario2712.dropcrate.data.library.Compilations> = settings.compilationNames
        .map { io.github.mario2712.dropcrate.data.library.Compilations(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, io.github.mario2712.dropcrate.data.library.Compilations(io.github.mario2712.dropcrate.data.library.Compilations.DEFAULT_NAMES))
    val compilationNames: StateFlow<List<String>> =
        settings.compilationNames.stateIn(viewModelScope, SharingStarted.Eagerly, io.github.mario2712.dropcrate.data.library.Compilations.DEFAULT_NAMES)
    fun setCompilationNames(input: String) {
        viewModelScope.launch { settings.setCompilationNames(input.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }
    }

    val singleTracks: StateFlow<io.github.mario2712.dropcrate.data.library.SingleTracks> = settings.singlesPrefixes
        .map { io.github.mario2712.dropcrate.data.library.SingleTracks(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, io.github.mario2712.dropcrate.data.library.SingleTracks(io.github.mario2712.dropcrate.data.library.SingleTracks.DEFAULT_PREFIXES))
    val singlesPrefixes: StateFlow<List<String>> =
        settings.singlesPrefixes.stateIn(viewModelScope, SharingStarted.Eagerly, io.github.mario2712.dropcrate.data.library.SingleTracks.DEFAULT_PREFIXES)
    fun setSinglesPrefixes(input: String) {
        viewModelScope.launch { settings.setSinglesPrefixes(input.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }
    }

    suspend fun allSongIds(): List<String> = browse.availableSongIds()

    /**
     * Songs zu einer Auswahl von Interpreten/Genres/Sammlungen/Alben/Ordnern ([GroupKeys]), Eintrag für Eintrag in
     * der jeweiligen Reihenfolge der Detailansicht; doppelte Songs (z. B. Features) nur einmal.
     */
    suspend fun resolveGroupSongs(keys: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (key in keys) {
            val parts = key.split(':', limit = 3)
            val songs: List<String> = when (parts[0]) {
                "p" -> {
                    val role = PersonRole.entries.firstOrNull { it.name == parts.getOrNull(1) }
                    val id = parts.getOrNull(2)?.toLongOrNull()
                    if (role == null || id == null) emptyList() else browse.observeSongsOfPerson(id, role).first().map { it.songId }
                }
                "g" -> parts.getOrNull(1)?.toLongOrNull()?.let { browse.observeSongsOfGenre(it).first().map { s -> s.songId } }.orEmpty()
                "c" -> parts.getOrNull(1)?.toLongOrNull()?.let { browse.observeSongsOfCollection(it).first().map { s -> s.songId } }.orEmpty()
                "a" -> parts.getOrNull(1)?.toLongOrNull()?.let { songsOfAlbum(it).first().map { s -> s.songId } }.orEmpty()
                "f" -> io.github.mario2712.dropcrate.data.library.FolderTree.songsRecursive(browse.observeFolderSongs().first(), key.removePrefix("f:")).map { it.songId }
                else -> emptyList()
            }
            out += songs
        }
        return out.toList()
    }

    // ---------- Statistiken (Kap. 2.16) ----------

    private val statsRepo = io.github.mario2712.dropcrate.data.stats.StatsRepository(db)
    private val _statsInput = MutableStateFlow<io.github.mario2712.dropcrate.data.stats.StatsInput?>(null)
    val statsInput: StateFlow<io.github.mario2712.dropcrate.data.stats.StatsInput?> = _statsInput.asStateFlow()
    fun refreshStats() { viewModelScope.launch { _statsInput.value = runCatching { statsRepo.load() }.getOrNull() } }

    fun tagIssueSongs(kind: TagIssue): Flow<List<SongRow>> = when (kind) {
        TagIssue.NO_COVER -> browse.observeWithoutCover()
        TagIssue.NO_YEAR -> browse.observeWithoutYear()
        TagIssue.NO_GENRE -> browse.observeWithoutGenre()
        TagIssue.NO_LYRICS -> browse.observeWithoutLyrics()
    }

    // ---------- Sicherung (Kap. 2.15) ----------

    val autoBackup: StateFlow<Boolean> = backups.autoBackupEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val lastBackup: StateFlow<Long?> = backups.lastAutoBackup.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val backupFolder: String get() = backups.backupDir().path
    fun backupFileName(): String = backups.suggestedFileName()

    /** Meldung für die Oberfläche (Erfolg/Fehler); wird nach dem Anzeigen mit [consumeBackupMessage] gelöscht. */
    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()
    fun consumeBackupMessage() { _backupMessage.value = null }

    private val _importPreview = MutableStateFlow<io.github.mario2712.dropcrate.data.backup.BackupData?>(null)
    val importPreview: StateFlow<io.github.mario2712.dropcrate.data.backup.BackupData?> = _importPreview.asStateFlow()
    private val _importReport = MutableStateFlow<io.github.mario2712.dropcrate.data.backup.ImportReport?>(null)
    val importReport: StateFlow<io.github.mario2712.dropcrate.data.backup.ImportReport?> = _importReport.asStateFlow()
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    fun setAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            backups.setAutoBackup(enabled)
            io.github.mario2712.dropcrate.work.BackupWorker.schedule(appContext, enabled)
        }
    }

    private fun backupJob(block: suspend () -> String) {
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch {
            _backupMessage.value = runCatching { block() }.getOrElse { "Fehler: " + (it.message ?: it.javaClass.simpleName) }.takeIf { it.isNotEmpty() }
            _backupBusy.value = false
        }
    }

    fun exportTo(uri: android.net.Uri, areas: Set<io.github.mario2712.dropcrate.data.backup.BackupArea>) = backupJob {
        val data = backups.create(areas)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            appContext.contentResolver.openOutputStream(uri)?.use { backups.writeZip(data, it) } ?: error("Datei konnte nicht geöffnet werden")
        }
        "Exportiert: ${data.states.size} Song-Einträge, ${data.playlists.size} Playlists, ${data.queues.size} Warteschlangen"
    }

    fun backupNow() = backupJob {
        val name = backups.writeLocalBackup().name
        val uploaded = runCatching { dropboxBackups.uploadPending() }
        "Gesichert: $name" + when {
            uploaded.getOrNull() != null -> " · auch in der Dropbox"
            uploaded.isFailure -> " · Dropbox-Upload fehlgeschlagen: " + (uploaded.exceptionOrNull()?.message ?: "")
            else -> ""
        }
    }

    /** Zuletzt in die Dropbox hochgeladene Sicherung. */
    val lastDropboxBackup: StateFlow<String?> = dropboxBackups.lastUploaded
    private val _dropboxBackupList = MutableStateFlow<List<io.github.mario2712.dropcrate.data.backup.RemoteBackup>?>(null)
    /** Liste für „Aus der Dropbox wiederherstellen“ (null = Dialog geschlossen). */
    val dropboxBackupList: StateFlow<List<io.github.mario2712.dropcrate.data.backup.RemoteBackup>?> = _dropboxBackupList.asStateFlow()
    fun openDropboxBackups() = backupJob {
        _dropboxBackupList.value = dropboxBackups.list()
        if (_dropboxBackupList.value.isNullOrEmpty()) "Keine Sicherungen in der Dropbox gefunden." else ""
    }
    fun closeDropboxBackups() { _dropboxBackupList.value = null }
    fun restoreFromDropbox(backup: io.github.mario2712.dropcrate.data.backup.RemoteBackup) {
        _dropboxBackupList.value = null
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch {
            runCatching {
                val file = dropboxBackups.download(backup)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.inputStream().use { backups.readZip(it) } }
            }.onSuccess { _importPreview.value = it }
                .onFailure { _backupMessage.value = "Wiederherstellen nicht möglich: " + (it.message ?: it.javaClass.simpleName) }
            _backupBusy.value = false
        }
    }

    fun readBackup(uri: android.net.Uri) {
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { backups.readZip(it) } ?: error("Datei konnte nicht geöffnet werden")
                }
            }.onSuccess { _importPreview.value = it }
                .onFailure { _backupMessage.value = "Import nicht möglich: " + (it.message ?: it.javaClass.simpleName) }
            _backupBusy.value = false
        }
    }

    fun cancelImport() { _importPreview.value = null }
    fun closeImportReport() { _importReport.value = null }

    fun runImport(areas: Set<io.github.mario2712.dropcrate.data.backup.BackupArea>, mode: io.github.mario2712.dropcrate.data.backup.ImportMode) {
        val data = _importPreview.value ?: return
        _importPreview.value = null
        _backupBusy.value = true
        viewModelScope.launch {
            runCatching { backups.import(data, areas, mode) }
                .onSuccess {
                    _importReport.value = it
                    _exceptions.value = scanner.exceptions()
                }
                .onFailure { _backupMessage.value = "Import fehlgeschlagen: " + (it.message ?: it.javaClass.simpleName) }
            _backupBusy.value = false
        }
    }

    // ---------- Tag-Ausgang (EDT-07) ----------

    val outboxCounts: StateFlow<io.github.mario2712.dropcrate.data.db.OutboxCounts> =
        outbox.observeCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), io.github.mario2712.dropcrate.data.db.OutboxCounts(0, 0, 0))
    val outboxRows: StateFlow<List<io.github.mario2712.dropcrate.data.db.OutboxRow>> =
        outbox.observeRows().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())
    fun resolveOutbox(songId: String, keepMine: Boolean) { viewModelScope.launch { outbox.resolve(songId, keepMine) } }
    fun retryOutbox(songId: String) { viewModelScope.launch { outbox.retry(songId) } }


    // ---------- Netzwerk, Quellen, Transfers (M6b) ----------

    val permissions: StateFlow<NetPermissions> = network.permissions
    val policy: StateFlow<NetworkPolicy> = networkSettings.policy.stateIn(viewModelScope, SharingStarted.Eagerly, NetworkPolicy.DEFAULT)
    val hideUnavailable: StateFlow<Boolean> = networkSettings.hideUnavailable.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val transferCounts: StateFlow<TransferCounts> = transfers.observeCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), TransferCounts(0, 0))
    val transferError: StateFlow<String?> = transfers.observeLastError().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), null)

    fun setSourceMode(mode: SourceMode) { viewModelScope.launch { networkSettings.setSourceMode(mode) } }
    fun setHideUnavailable(hide: Boolean) { viewModelScope.launch { networkSettings.setHideUnavailable(hide) } }
    fun setRule(net: NetworkClass, action: NetAction, decision: Decision) {
        viewModelScope.launch { networkSettings.setPolicy(policy.value.with(net, action, decision)) }
    }
    fun resetRules() { viewModelScope.launch { networkSettings.setPolicy(NetworkPolicy.DEFAULT) } }
    fun clearFinishedTransfers() { viewModelScope.launch { transfers.clearFinished() } }

    /** Legt Transfer-Aufträge an; liefert die Anzahl neuer Aufträge. */
    suspend fun enqueueTransfer(type: TransferType, songIds: List<String>): Int = transfers.enqueue(type, songIds)

    /** Filtert Song-IDs auf die, für die eine Aktion sinnvoll ist (lokal / Dropbox vorhanden). */
    suspend fun transferCandidates(type: TransferType, songIds: List<String>): List<String> {
        val sources = songIds.distinct().chunked(500).flatMap { browse.fileSources(it) }.groupBy({ it.songId }, { it.source })
        return songIds.distinct().filter { id ->
            val s = sources[id].orEmpty()
            when (type) {
                TransferType.DOWNLOAD -> FileSource.DROPBOX in s && FileSource.LOCAL !in s
                TransferType.UPLOAD -> FileSource.LOCAL in s && FileSource.DROPBOX !in s
                TransferType.REMOVE_LOCAL -> FileSource.LOCAL in s && FileSource.DROPBOX in s
            }
        }
    }

    // ---------- Dropbox ----------

    val dropboxConfigured: Boolean get() = dropboxAuth.isConfigured
    val dropboxAccount: StateFlow<DropboxAccount> = dropboxAuth.account
    val dropboxState: StateFlow<DropboxSyncState> = dropboxSync.state
    val dropboxRoot: StateFlow<String> = settings.dropboxRoot.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val cacheSizeMb: StateFlow<Int> = settings.cacheSizeMb.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_CACHE_MB)
    val prefetchCount: StateFlow<Int> = settings.prefetchCount.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_PREFETCH)

    private val _cacheUsedBytes = MutableStateFlow(0L)
    val cacheUsedBytes: StateFlow<Long> = _cacheUsedBytes.asStateFlow()

    fun refreshCacheUsage() { viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { _cacheUsedBytes.value = streaming.usedBytes() } }
    fun clearCache() { viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { streaming.clear(); _cacheUsedBytes.value = streaming.usedBytes() } }
    fun connectDropbox(activityContext: android.content.Context) = dropboxAuth.startLogin(activityContext)
    fun disconnectDropbox() = dropboxAuth.disconnect()
    fun syncDropbox() { dropboxSync.sync() }
    fun setDropboxRoot(path: String) { viewModelScope.launch { settings.setDropboxRoot(path); dropboxSync.sync() } }
    fun setCacheSizeMb(input: String) { input.trim().toIntOrNull()?.let { viewModelScope.launch { settings.setCacheSizeMb(it) } } }
    fun setPrefetchCount(input: String) { input.trim().toIntOrNull()?.let { viewModelScope.launch { settings.setPrefetchCount(it) } } }


    // ---------- Playlists & automatische Listen ----------

    val playlistRows: StateFlow<List<PlaylistRow>> =
        playlists.observePlaylists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())

    fun smartList(kind: SmartList): Flow<List<SongRow>> = when (kind) {
        SmartList.ALL -> browse.observeAllSongs()
        SmartList.FAVORITES -> browse.observeFavorites()
        SmartList.RECENTLY_ADDED -> browse.observeRecentlyAdded(SMART_LIMIT)
        SmartList.RECENTLY_PLAYED -> browse.observeRecentlyPlayed(SMART_LIMIT)
        SmartList.MOST_PLAYED -> browse.observeMostPlayed(SMART_LIMIT)
        SmartList.NEVER_PLAYED -> browse.observeNeverPlayed()
        SmartList.FORGOTTEN -> browse.observeForgotten(System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000)
        SmartList.OFTEN_SKIPPED -> browse.observeOftenSkipped()
        SmartList.NEW_DISCOVERIES -> browse.observeNewDiscoveries(
            java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
    }

    fun playlistEntries(playlistId: Long): Flow<List<PlaylistEntryRow>> = playlists.observeEntries(playlistId)

    suspend fun createPlaylist(name: String, songIds: List<String> = emptyList()): Long = playlists.create(name, songIds)
    suspend fun addToPlaylist(playlistId: Long, songIds: List<String>): AddResult = playlists.add(playlistId, songIds)
    fun renamePlaylist(id: Long, name: String) { viewModelScope.launch { playlists.rename(id, name) } }
    fun deletePlaylist(id: Long) { viewModelScope.launch { playlists.delete(id) } }
    fun removeFromPlaylist(id: Long, index: Int) { viewModelScope.launch { playlists.removeAt(id, index) } }
    fun movePlaylistEntry(id: Long, from: Int, to: Int) { viewModelScope.launch { playlists.move(id, from, to) } }

    // ---------- Suche ----------

    suspend fun search(query: String): SearchResults {
        val q = query.trim()
        if (q.length < 2) return SearchResults()
        val pattern = LikePattern.contains(q)
        return SearchResults(
            songs = browse.searchSongs(pattern, 100),
            albums = browse.searchAlbums(pattern, 30),
            artists = browse.searchPersons(pattern, PersonRole.ARTIST, 30),
            albumArtists = browse.searchPersons(pattern, PersonRole.ALBUM_ARTIST, 30),
            composers = browse.searchPersons(pattern, PersonRole.COMPOSER, 30),
        )
    }

    companion object {
        const val SMART_LIMIT = 200
    }


    val scanState: StateFlow<ScanState> = scanner.state

    val songCount: StateFlow<Int> = browse.observeAvailableSongCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), 0)
    val folderSongs: StateFlow<List<FolderSongRow>> =
        browse.observeFolderSongs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())
    /** Bereich „Musik / Soundtracks / Alle“ für Alben, Interpreten und Genres (gilt in allen drei Tabs gleich). */
    val libraryArea: StateFlow<LibraryArea> = settings.libraryArea.map { LibraryArea.fromCode(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryArea.ALL)
    fun setLibraryArea(area: LibraryArea) { viewModelScope.launch { settings.setLibraryArea(area.code) } }
    val soundtrackFolders: StateFlow<List<String>> =
        settings.soundtrackFolders.stateIn(viewModelScope, SharingStarted.Eagerly, io.github.mario2712.dropcrate.data.library.LibrarySettings.DEFAULT_SOUNDTRACK_FOLDERS)
    fun setSoundtrackFolders(input: String) {
        viewModelScope.launch {
            settings.setSoundtrackFolders(input.split(',').map { it.trim().trim('/') }.filter { it.isNotEmpty() && '/' !in it }.distinct())
        }
    }
    private val areaArgs = kotlinx.coroutines.flow.combine(libraryArea, soundtrackFolders) { a, f ->
        a.code to f.joinToString("|", prefix = "|", postfix = "|") { it.lowercase() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val albums: StateFlow<List<AlbumRow>> = areaArgs.flatMapLatest { (a, f) -> browse.observeAlbums(a, f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val genres: StateFlow<List<NamedCountRow>> = areaArgs.flatMapLatest { (a, f) -> browse.observeGenres(a, f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val collections: StateFlow<List<NamedCountRow>> = areaArgs.flatMapLatest { (a, f) -> browse.observeCollections(a, f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())

    /** Alle Alben unabhängig vom Bereich (z. B. für den Album-Kopf, wenn das Album aus einer anderen Ansicht geöffnet wird). */
    val allAlbums: StateFlow<List<AlbumRow>> = browse.observeAlbums(0, "").stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())

    val localRoot: StateFlow<String> = settings.localRoot.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val separators: StateFlow<List<String>> = settings.separators.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val maxQueues: StateFlow<Int> = settings.maxQueues.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_MAX_QUEUES)
    val queueCleanupDays: StateFlow<Int> =
        settings.queueCleanupDays.stateIn(viewModelScope, SharingStarted.Eagerly, LibrarySettings.DEFAULT_QUEUE_CLEANUP_DAYS)

    val jumpToNowPlaying: StateFlow<Boolean> = settings.jumpToNowPlaying.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setJumpToNowPlaying(enabled: Boolean) { viewModelScope.launch { settings.setJumpToNowPlaying(enabled) } }

    val onlineSearch: StateFlow<Boolean> = settings.onlineSearchEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setOnlineSearch(enabled: Boolean) { viewModelScope.launch { settings.setOnlineSearchEnabled(enabled) } }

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

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun persons(role: PersonRole): Flow<List<io.github.mario2712.dropcrate.data.db.PersonListRow>> =
        areaArgs.flatMapLatest { (a, f) -> browse.observePersons(role, a, f) }

    val albumInMediaControls: StateFlow<Boolean> = settings.albumInMediaControls.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setAlbumInMediaControls(enabled: Boolean) { viewModelScope.launch { settings.setAlbumInMediaControls(enabled) } }

    val hideGuestOnlyArtists: StateFlow<Boolean> = settings.hideGuestOnlyArtists.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setHideGuestOnlyArtists(hide: Boolean) { viewModelScope.launch { settings.setHideGuestOnlyArtists(hide) } }

    val markFavoritesInLists: StateFlow<Boolean> = settings.markFavoritesInLists.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setMarkFavoritesInLists(on: Boolean) { viewModelScope.launch { settings.setMarkFavoritesInLists(on) } }

    /** Song-IDs aller Favoriten (leer, wenn die Markierung in Listen ausgeschaltet ist). */
    val favoriteIds: StateFlow<Set<String>> = kotlinx.coroutines.flow.combine(db.userStateDao().observeFavoriteIds(), settings.markFavoritesInLists) { ids, on ->
        if (on) ids.toHashSet() else emptySet()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    fun songsOfAlbum(albumId: Long): Flow<List<SongRow>> =
        kotlinx.coroutines.flow.combine(browse.observeSongsOfAlbum(albumId), browse.observeExtraSongsOfAlbum(albumId)) { own, extra ->
            if (extra.isEmpty()) own else sortAlbumSongs(own + extra)
        }
    fun songsOfPerson(personId: Long, role: PersonRole): Flow<List<SongRow>> = browse.observeSongsOfPerson(personId, role)
    fun albumsOfPerson(personId: Long, role: PersonRole): Flow<List<AlbumRow>> = browse.observeAlbumsOfPerson(personId, role)
    fun songsOfGenre(genreId: Long): Flow<List<SongRow>> = browse.observeSongsOfGenre(genreId)
    fun songsOfCollection(collectionId: Long): Flow<List<SongRow>> = browse.observeSongsOfCollection(collectionId)
    fun albumsOfCollection(collectionId: Long): Flow<List<AlbumRow>> = browse.observeAlbumsOfCollection(collectionId)

    fun songDetails(songId: String): Flow<io.github.mario2712.dropcrate.data.db.SongDetails?> = browse.observeSongDetails(songId)

    val duplicateSongs: StateFlow<List<SongRow>> = browse.observeDuplicateSongs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyList())
    val duplicateFiles: StateFlow<Map<String, List<io.github.mario2712.dropcrate.data.db.SongFileRow>>> =
        browse.observeDuplicateFiles().map { rows -> rows.groupBy { it.songId } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), emptyMap())

    val skippedLocal: StateFlow<io.github.mario2712.dropcrate.data.library.SkippedList> =
        settings.skipped("LOCAL").stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), io.github.mario2712.dropcrate.data.library.SkippedList())
    val skippedDropbox: StateFlow<io.github.mario2712.dropcrate.data.library.SkippedList> =
        settings.skipped("DROPBOX").stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), io.github.mario2712.dropcrate.data.library.SkippedList())

    /** Hat das Album eigene Dateien (sonst besteht es nur aus „Auch auf Album“-Einträgen)? */
    fun albumHasOwnSongs(albumId: Long): Flow<Boolean> = browse.observeSongsOfAlbum(albumId).map { it.isNotEmpty() }

    suspend fun albumInfo(title: String, albumArtist: String): io.github.mario2712.dropcrate.data.db.AlbumInfoEntity? =
        db.indexDao().albumInfo(title, albumArtist)

    /** Speichert Jahr/Cover eines Albums ohne eigene Datei; beides leer entfernt die Album-Info. */
    fun saveAlbumInfo(title: String, albumArtist: String, year: Int?, coverKey: String?, area: Int? = null) {
        viewModelScope.launch {
            val dao = db.indexDao()
            if (year == null && coverKey == null && area == null) dao.deleteAlbumInfo(title, albumArtist)
            else dao.upsertAlbumInfo(io.github.mario2712.dropcrate.data.db.AlbumInfoEntity(title, albumArtist, year, coverKey, area))
        }
    }

    /** Bild aus der Galerie verkleinern (max. 1000 px) und im Cover-Speicher ablegen. */
    suspend fun storeCoverImage(uri: android.net.Uri): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1000) sample *= 2
            val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@runCatching null
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
            coverStore.save(out.toByteArray())
        }.getOrNull()
    }

    fun mainArtistAlbumIds(personId: Long): Flow<Set<Long>> = browse.observeMainArtistAlbumIds(personId).map { it.toSet() }

    fun playCountsOfPerson(personId: Long, role: PersonRole): Flow<Map<String, Int>> =
        browse.observePlayCountsOfPerson(personId, role).map { rows -> rows.associate { it.songId to it.playCount } }

    fun collaborators(personId: Long, role: PersonRole): Flow<List<io.github.mario2712.dropcrate.data.db.CollaboratorRow>> =
        browse.observeCollaborators(
            personId,
            if (role == PersonRole.COMPOSER || role == PersonRole.LYRICIST) listOf("COMPOSER", "LYRICIST") else listOf("ARTIST", "ALBUM_ARTIST"),
        )

    fun alsoOnOfSong(songId: String): Flow<List<io.github.mario2712.dropcrate.data.db.AlsoOnRow>> = browse.observeAlsoOnOfSong(songId)

    fun filesOfSong(songId: String): Flow<List<io.github.mario2712.dropcrate.data.db.SongFileEntity>> = db.indexDao().observeFilesOfSong(songId)

    /** Dateien eines Songs neu einlesen und neu zuordnen (z. B. wenn eine Datei falsch zugeordnet ist). */
    fun reidentifySong(songId: String) {
        viewModelScope.launch {
            db.indexDao().clearFingerprints(songId)
            scanner.scanLocal()?.join()
            if (dropboxAuth.account.value.connected) dropboxSync.sync()
        }
    }

    /** Alle Dateien neu einlesen (lokal sofort, Dropbox im Hintergrund). Favoriten, Playlists und Zähler bleiben. */
    fun reindexAll() {
        viewModelScope.launch {
            db.indexDao().clearAllFingerprints()
            scanner.scanLocal()?.join()
            if (dropboxAuth.account.value.connected) dropboxSync.sync()
        }
    }

    fun coverFile(key: String?): File? = key?.let { coverStore.fileFor(it) }

    /** Startet einen Scan, sofern die Berechtigung vorhanden ist (sonst wird PermissionMissing gemeldet). */
    fun scan() {
        viewModelScope.launch {
            scanner.scanLocal()?.join()
            if (dropboxAuth.account.value.connected) dropboxSync.sync()
        }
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

data class SearchResults(
    val songs: List<SongRow> = emptyList(),
    val albums: List<AlbumRow> = emptyList(),
    val artists: List<NamedCountRow> = emptyList(),
    val albumArtists: List<NamedCountRow> = emptyList(),
    val composers: List<NamedCountRow> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && albumArtists.isEmpty() && composers.isEmpty()
}

/** Automatische Listen im Playlists-Tab (PLS-06). */
enum class SmartList(val label: String) {
    ALL("Alle Titel"),
    FAVORITES("Favoriten"),
    RECENTLY_ADDED("Zuletzt hinzugefügt"),
    RECENTLY_PLAYED("Zuletzt gespielt"),
    MOST_PLAYED("Meistgespielt"),
    NEVER_PLAYED("Nicht gespielt"),
    FORGOTTEN("Lange nicht gehört"),
    OFTEN_SKIPPED("Oft übersprungen"),
    NEW_DISCOVERIES("Neu entdeckt"),
}

/** Listen fehlender Tags (STA-05). */
enum class TagIssue(val label: String) {
    NO_COVER("Ohne Cover"),
    NO_YEAR("Ohne Jahr"),
    NO_GENRE("Ohne Genre"),
    NO_LYRICS("Ohne Songtext"),
}


/** Reihenfolge im Album: CD (fehlend = 1), Titelnummer (fehlend zuletzt), Titel – wie in der Datenbankabfrage. */
fun sortAlbumSongs(songs: List<SongRow>): List<SongRow> = songs.sortedWith(
    compareBy<SongRow>({ it.discNo ?: 1 }, { it.trackNo == null }, { it.trackNo ?: 0 }, { (it.title ?: "").lowercase() }),
)
