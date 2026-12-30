package io.github.mario2712.dropcrate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.library.ScanState
import io.github.mario2712.dropcrate.ui.library.AlbumDetail
import io.github.mario2712.dropcrate.ui.library.AlbumsTab
import io.github.mario2712.dropcrate.ui.library.ArtistsTab
import io.github.mario2712.dropcrate.ui.library.CollectionDetail
import io.github.mario2712.dropcrate.ui.library.CompilationsDetail
import io.github.mario2712.dropcrate.ui.library.FoldersTab
import io.github.mario2712.dropcrate.ui.library.GenreDetail
import io.github.mario2712.dropcrate.ui.library.GenresTab
import io.github.mario2712.dropcrate.ui.library.LibDest
import io.github.mario2712.dropcrate.ui.library.LibraryActions
import io.github.mario2712.dropcrate.ui.library.LibraryViewModel
import io.github.mario2712.dropcrate.ui.library.PersonDetail
import io.github.mario2712.dropcrate.ui.library.StatusBanner
import io.github.mario2712.dropcrate.ui.library.SheetAction
import io.github.mario2712.dropcrate.ui.library.SongActionSheet
import io.github.mario2712.dropcrate.ui.library.SongSheetActions
import io.github.mario2712.dropcrate.ui.player.LyricsDialog
import io.github.mario2712.dropcrate.ui.tagedit.TagEditorScreen
import io.github.mario2712.dropcrate.ui.tagedit.TagEditorViewModel
import androidx.compose.material3.Text
import io.github.mario2712.dropcrate.ui.library.AddToPlaylistDialog
import io.github.mario2712.dropcrate.ui.library.NameDialog
import io.github.mario2712.dropcrate.ui.library.PlaylistDetail
import io.github.mario2712.dropcrate.ui.library.PlaylistsTab
import io.github.mario2712.dropcrate.ui.library.SearchTab
import io.github.mario2712.dropcrate.ui.library.SmartListDetail
import io.github.mario2712.dropcrate.ui.navigation.MainTab
import io.github.mario2712.dropcrate.ui.player.MiniPlayer
import io.github.mario2712.dropcrate.ui.player.NowPlayingScreen
import io.github.mario2712.dropcrate.ui.player.PlayerViewModel
import io.github.mario2712.dropcrate.ui.player.QueueScreen
import io.github.mario2712.dropcrate.ui.screens.MoreScreen
import io.github.mario2712.dropcrate.ui.screens.PlaceholderScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Hauptgerüst: Tabs (HorizontalPager, Wechsel nur per Antippen) + untere Icon-Leiste mit Indikator über dem aktiven Tab. */
@Composable
fun DropcrateRoot(vm: LibraryViewModel, playerVm: PlayerViewModel, tagVm: TagEditorViewModel) {
    val tabs = MainTab.entries
    // Start im Wiedergabe-Tab (aktueller Titel); gibt es keine Wiedergabe, geht es zu den Album-Künstlern.
    val pagerState = rememberPagerState(initialPage = MainTab.NowPlaying.ordinal) { tabs.size }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scanState by vm.scanState.collectAsStateWithLifecycle()
    val playerState by playerVm.state.collectAsStateWithLifecycle()
    var startChecked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (startChecked) return@LaunchedEffect
        // Die zuletzt aktive Warteschlange wird beim Start im Hintergrund wiederhergestellt – darauf warten.
        // (Direkt auf den StateFlow warten: snapshotFlow würde Änderungen eines StateFlow nicht bemerken.)
        val hasMedia = kotlinx.coroutines.withTimeoutOrNull(4_000) { playerVm.state.first { it.hasMedia } } != null
        // Ohne Wiedergabe: Interpreten-Tab (zeigt standardmäßig die Album-Künstler)
        if (!hasMedia && pagerState.currentPage == MainTab.NowPlaying.ordinal) pagerState.scrollToPage(MainTab.Artists.ordinal)
        startChecked = true
    }
    var addToPlaylist by remember { mutableStateOf<List<String>?>(null) }
    var saveQueue by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var genreToCollection by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var songSheet by remember { mutableStateOf<Pair<String, List<SheetAction>>?>(null) }
    var lyricsFor by remember { mutableStateOf<Pair<String, String?>?>(null) }

    // Zurück-Stapel je Tab
    val stacks = remember { mutableStateMapOf<MainTab, List<LibDest>>() }
    fun stackOf(tab: MainTab): List<LibDest> = stacks[tab] ?: listOf(if (tab == MainTab.Folders) LibDest.Folder("") else LibDest.Root)
    val currentTab = tabs[pagerState.currentPage]

    // Berechtigung bei jedem Zurückkehren in die App prüfen; sobald erteilt, scannen.
    var hasPermission by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    val latestScanState by rememberUpdatedState(scanState)
    // Tastatur nur in Eingabefeldern: beim Verlassen der App und beim Tab-Wechsel den Fokus abgeben,
    // sonst bekäme ein zuletzt benutztes Suchfeld beim Zurückkehren wieder den Fokus samt Tastatur.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) { focusManager.clearFocus(force = true) }

    LifecycleResumeEffect(Unit) {
        val granted = Environment.isExternalStorageManager()
        val state = latestScanState
        if (granted && (!hasPermission || state is ScanState.Idle || state is ScanState.PermissionMissing)) vm.scan()
        hasPermission = granted
        onPauseOrDispose { focusManager.clearFocus(force = true) }
    }

    // Zurück auf Tab-Ebene: zum zuletzt benutzten Tab; ohne Verlauf „Zum Beenden nochmal zurück“.
    // (Vor den anderen Zurück-Handlern registriert, damit Auswahl, Unterseiten und Dialoge Vorrang haben.)
    val tabHistory = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
    var lastPage by remember { androidx.compose.runtime.mutableIntStateOf(pagerState.currentPage) }
    var backNavigation by remember { mutableStateOf(false) }
    var lastBackPress by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
        val page = pagerState.currentPage
        if (page != lastPage) {
            if (!backNavigation) {
                tabHistory.remove(lastPage)
                tabHistory.add(lastPage)
                while (tabHistory.size > 20) tabHistory.removeAt(0)
            }
            backNavigation = false
            lastPage = page
        }
    }
    val backContext = androidx.compose.ui.platform.LocalContext.current
    BackHandler {
        val previous = tabHistory.removeLastOrNull()?.takeIf { it != pagerState.currentPage }
        if (previous != null) {
            backNavigation = true
            scope.launch { pagerState.scrollToPage(previous) }
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPress < 2_000) {
                (backContext as? android.app.Activity)?.finish()
            } else {
                lastBackPress = now
                android.widget.Toast.makeText(backContext, "Zum Beenden nochmal zurück", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler(enabled = stackOf(currentTab).size > 1) {
        stacks[currentTab] = stackOf(currentTab).dropLast(1)
    }

    // Mehrfachauswahl in Song-Listen (lang drücken). Zurück beendet sie; beim Wechsel der Ansicht wird sie verworfen.
    val selection = remember { io.github.mario2712.dropcrate.ui.library.SongSelection() }
    // Auswahl von Interpreten, Genres, Alben, Ordnern … (Kombinationen abspielen)
    val groupSelection = remember { io.github.mario2712.dropcrate.ui.library.SongSelection() }
    BackHandler(enabled = selection.active || groupSelection.active) { selection.clear(); groupSelection.clear() }
    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage, stackOf(currentTab).last()) { selection.clear(); groupSelection.clear() }
    // Immer nur eine der beiden Auswahlen aktiv
    androidx.compose.runtime.LaunchedEffect(selection.active) { if (selection.active) groupSelection.clear() }
    androidx.compose.runtime.LaunchedEffect(groupSelection.active) { if (groupSelection.active) selection.clear() }

    /** „Als nächstes“ / „Anhängen“ mit Rückmeldung (bereits vorhandene Songs kommen nicht doppelt hinzu). */
    fun enqueue(ids: List<String>, next: Boolean, label: String) {
        playerVm.addSongs(ids, next, label) { r ->
            val msg = when {
                r.moved -> "Wird als nächstes gespielt"
                r.added == 0 -> if (r.skipped == 1) "Bereits in der Warteschlange" else "Alle ${r.skipped} Titel sind bereits in der Warteschlange"
                else -> {
                    val n = if (r.added == 1) "1 Titel" else "${r.added} Titel"
                    (if (next) "$n werden als nächstes gespielt" else "$n zur Warteschlange hinzugefügt") +
                        if (r.skipped > 0) " (${r.skipped} bereits enthalten)" else ""
                }
            }
            scope.launch { snackbar.showSnackbar(msg) }
        }
    }

    /** Alle vorhandenen Songs zufällig (gleiche Warteschlange wie die Liste „Alle Titel“). */
    fun shuffleAll() {
        scope.launch {
            val ids = vm.allSongIds()
            if (ids.isEmpty()) return@launch
            playerVm.playAll(
                io.github.mario2712.dropcrate.data.queue.QueueSource(
                    io.github.mario2712.dropcrate.data.db.QueueSourceType.SMART_LIST,
                    io.github.mario2712.dropcrate.ui.library.SmartList.ALL.name,
                    io.github.mario2712.dropcrate.ui.library.SmartList.ALL.label,
                ),
                ids, true,
            )
            pagerState.switchTo(MainTab.NowPlaying.ordinal)
        }
    }

    fun actionsFor(tab: MainTab) = LibraryActions(
        navigate = { dest -> stacks[tab] = stackOf(tab) + dest },
        back = { if (stackOf(tab).size > 1) stacks[tab] = stackOf(tab).dropLast(1) },
        onPlay = { source, ids, index ->
            playerVm.play(source, ids, index)
            if (vm.jumpToNowPlaying.value) scope.launch { pagerState.switchTo(MainTab.NowPlaying.ordinal) }
        },
        onPlayAll = { source, ids, shuffle ->
            playerVm.playAll(source, ids, shuffle)
            if (vm.jumpToNowPlaying.value) scope.launch { pagerState.switchTo(MainTab.NowPlaying.ordinal) }
        },
        onShuffleAll = { shuffleAll() },
        onAddToQueue = { ids, next, label ->
            enqueue(ids, next, label)
        },
        onAddToPlaylist = { ids -> addToPlaylist = ids },
        onToggleFavorite = { id -> playerVm.toggleFavorite(id) },
        onEditTags = { ids -> if (ids.isNotEmpty()) tagVm.open(ids) },
        onGenreToCollection = { id, name -> genreToCollection = id to name },
        openSongSheet = { id, extras -> songSheet = id to extras },
    )

    // Einmal pro Tab erzeugen: neue Instanzen bei jeder Neuzusammensetzung würden alle Tab-Seiten neu aufbauen (Ruckeln).
    val tabActions = remember { tabs.associateWith { actionsFor(it) } }
    val saveableHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    val netPermissions by vm.permissions.collectAsStateWithLifecycle()
    val hideUnavailable by vm.hideUnavailable.collectAsStateWithLifecycle()
    val confirmStream by playerVm.streamConfirmationRequested.collectAsStateWithLifecycle()
    if (confirmStream) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = playerVm::declineStreaming,
            title = { Text("Über ${netPermissions.network.label} streamen?") },
            text = { Text("Der nächste Titel liegt nur in der Dropbox. Bis zum nächsten Netzwechsel nicht mehr fragen?") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = playerVm::confirmStreaming) { Text("Streamen") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = playerVm::declineStreaming) { Text("Nicht jetzt") } },
        )
    }
    // Roaming-Hinweis beim Wechsel ins Roaming (SRC-04)
    androidx.compose.runtime.LaunchedEffect(netPermissions.network) {
        if (netPermissions.network == io.github.mario2712.dropcrate.data.network.NetworkClass.ROAMING) {
            snackbar.showSnackbar("Roaming erkannt – es werden nur lokale Titel gespielt")
        }
    }

    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    androidx.compose.runtime.CompositionLocalProvider(
        io.github.mario2712.dropcrate.ui.library.LocalAvailability provides io.github.mario2712.dropcrate.ui.library.Availability(netPermissions, hideUnavailable),
        io.github.mario2712.dropcrate.ui.library.LocalSongSelection provides selection,
        io.github.mario2712.dropcrate.ui.library.LocalGroupSelection provides groupSelection,
        io.github.mario2712.dropcrate.ui.library.LocalLibraryVm provides vm,
        io.github.mario2712.dropcrate.ui.library.LocalFavoriteIds provides favoriteIds,
    ) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
          Column {
            if (selection.active) {
                val ids = selection.orderedIds()
                fun label() = if (ids.size == 1) "1 Titel" else "${ids.size} Titel"
                io.github.mario2712.dropcrate.ui.library.SelectionActionBar(
                    vm = vm,
                    songIds = ids,
                    // Markier-Reihenfolge (z. B. für „Auch auf Album“ mit fortlaufenden Nummern)
                    onEditTags = { tagVm.open(selection.selected.toList()); selection.clear() },
                    onPlayNext = {
                        enqueue(ids, true, label()); selection.clear()
                    },
                    onAddToQueue = {
                        enqueue(ids, false, label()); selection.clear()
                    },
                    onAddToPlaylist = { addToPlaylist = ids; selection.clear() },
                    onFavorite = { fav ->
                        playerVm.setFavorite(ids, fav); selection.clear()
                        scope.launch { snackbar.showSnackbar(if (fav) "${label()} zu Favoriten" else "${label()} aus Favoriten entfernt") }
                    },
                )
            } else if (groupSelection.active) {
                val keys = groupSelection.orderedIds()
                val label = io.github.mario2712.dropcrate.ui.library.GroupKeys.queueLabel(keys.map { groupSelection.labels[it] ?: "?" })
                val source = io.github.mario2712.dropcrate.data.queue.QueueSource(
                    io.github.mario2712.dropcrate.data.db.QueueSourceType.CUSTOM, "mix:" + keys.sorted().joinToString(","), label,
                )
                fun withSongs(block: (List<String>) -> Unit) {
                    groupSelection.clear()
                    scope.launch {
                        val ids = vm.resolveGroupSongs(keys)
                        if (ids.isEmpty()) snackbar.showSnackbar("Keine Titel gefunden") else block(ids)
                    }
                }
                io.github.mario2712.dropcrate.ui.library.GroupActionBar(
                    onPlay = { withSongs { ids -> tabActions.getValue(currentTab).onPlayAll(source, ids, false) } },
                    onShuffle = { withSongs { ids -> tabActions.getValue(currentTab).onPlayAll(source, ids, true) } },
                    onPlayNext = { withSongs { ids -> enqueue(ids, true, label) } },
                    onAddToQueue = { withSongs { ids -> enqueue(ids, false, label) } },
                    onAddToPlaylist = { withSongs { ids -> addToPlaylist = ids } },
                    onEditTags = { withSongs { ids -> tagVm.open(ids) } },
                )
            } else if (playerState.hasMedia && currentTab != MainTab.NowPlaying) {
                MiniPlayer(
                    state = playerState,
                    onOpen = { scope.launch { pagerState.switchTo(MainTab.NowPlaying.ordinal) } },
                    onPlayPause = playerVm::togglePlayPause,
                    onNext = playerVm::next,
                )
            }
            BottomTabBar(
                tabs = tabs,
                selectedIndex = pagerState.currentPage,
                onSelect = { index ->
                    val tab = tabs[index]
                    if (index == pagerState.currentPage) {
                        stacks.remove(tab) // erneutes Antippen: zurück zur Tab-Wurzel
                    } else {
                        scope.launch { pagerState.switchTo(index) }
                    }
                },
            )
          }
        },
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding(),
        ) {
            if (selection.active) {
                io.github.mario2712.dropcrate.ui.library.SelectionTopBar(selection.count, onSelectAll = selection::selectAll, onClear = selection::clear)
            } else if (groupSelection.active) {
                io.github.mario2712.dropcrate.ui.library.SelectionTopBar(groupSelection.count, onSelectAll = groupSelection::selectAll, onClear = groupSelection::clear)
            }
            if (currentTab in LIBRARY_TABS) {
                StatusBanner(scanState, hasPermission, onOpenSettings = { scope.launch { pagerState.switchTo(MainTab.More.ordinal) } })
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                // Tabs nur per Antippen unten wechseln, nicht per Wischen.
                userScrollEnabled = false,
                beyondViewportPageCount = 0,
            ) { page ->
                val tab = tabs[page]
                val actions = tabActions.getValue(tab)
                val stack = stackOf(tab)
                val dest = stack.last()
                // Eigener gespeicherter Zustand je Ziel (Chips, Scrollposition …): Zurück landet wieder genau dort.
                saveableHolder.SaveableStateProvider("${tab.name}/${stack.size}/$dest") {
                when (dest) {
                    is LibDest.Folder -> FoldersTab(vm, dest.path, actions)
                    is LibDest.Album -> AlbumDetail(vm, dest, actions)
                    is LibDest.Person -> PersonDetail(vm, dest, actions)
                    is LibDest.Genre -> GenreDetail(vm, dest, actions)
                    is LibDest.Collection -> CollectionDetail(vm, dest, actions)
                    is LibDest.Smart -> SmartListDetail(vm, dest, actions)
                    is LibDest.Playlist -> PlaylistDetail(vm, dest, actions)
                    LibDest.Stats -> io.github.mario2712.dropcrate.ui.stats.StatsScreen(vm, actions)
                    LibDest.Wrapped -> io.github.mario2712.dropcrate.ui.stats.WrappedScreen(vm, actions)
                    LibDest.Compilations -> CompilationsDetail(vm, actions)
                    LibDest.Duplicates -> io.github.mario2712.dropcrate.ui.stats.DuplicatesDetail(vm, actions)
                    LibDest.Skipped -> io.github.mario2712.dropcrate.ui.stats.SkippedDetail(vm, actions)
                    LibDest.UnheardAlbums -> io.github.mario2712.dropcrate.ui.stats.UnheardAlbumsDetail(vm, actions)
                    is LibDest.ArtistSingles -> io.github.mario2712.dropcrate.ui.library.ArtistSinglesDetail(vm, dest, actions)
                    is LibDest.TagIssueList -> io.github.mario2712.dropcrate.ui.stats.TagIssueDetail(vm, dest, actions)
                    LibDest.Root -> when (tab) {
                        MainTab.Albums -> AlbumsTab(vm, actions)
                        MainTab.Artists -> ArtistsTab(vm, actions)
                        MainTab.Genres -> GenresTab(vm, actions)
                        MainTab.Playlists -> PlaylistsTab(vm, actions)
                        MainTab.Search -> SearchTab(vm, actions)
                        MainTab.More -> MoreScreen(vm)
                        MainTab.NowPlaying -> NowPlayingScreen(playerVm, onAddToPlaylist = { addToPlaylist = listOf(it) }, onMore = { songSheet = it to emptyList() }, onShuffleAll = { shuffleAll() }) {
                            scope.launch { pagerState.switchTo(MainTab.Queues.ordinal) }
                        }
                        MainTab.Queues -> QueueScreen(
                            playerVm,
                            onSaveAsPlaylist = { name, ids -> saveQueue = name to ids },
                            onMore = { sid, remove ->
                                songSheet = sid to listOfNotNull(
                                    remove?.let { r -> SheetAction("Aus Warteschlange entfernen", androidx.compose.material.icons.Icons.Filled.RemoveCircleOutline, r) },
                                )
                            },
                        ) { message, undo ->
                            scope.launch {
                                val result = snackbar.showSnackbar(message, actionLabel = "Rückgängig", duration = SnackbarDuration.Short)
                                if (result == SnackbarResult.ActionPerformed) undo()
                            }
                        }
                        else -> PlaceholderScreen(tab)
                    }
                }
                }
            }
        }
    }

    addToPlaylist?.let { ids ->
        AddToPlaylistDialog(
            vm, ids,
            onDone = { msg -> addToPlaylist = null; scope.launch { snackbar.showSnackbar(msg) } },
            onDismiss = { addToPlaylist = null },
        )
    }
    // Wechselt in einen Tab und öffnet dort ein Ziel (Navigation aus dem Aktionsblatt).
    fun goTo(tab: MainTab, dest: LibDest) {
        stacks[tab] = listOf(if (tab == MainTab.Folders) LibDest.Folder("") else LibDest.Root) + dest
        scope.launch { pagerState.switchTo(tab.ordinal) }
    }
    songSheet?.let { (id, extras) ->
        SongActionSheet(
            vm = vm,
            songId = id,
            extras = extras,
            actions = SongSheetActions(
                playNext = { sid, label -> enqueue(listOf(sid), true, label) },
                addToQueue = { sid, label -> enqueue(listOf(sid), false, label) },
                addToPlaylist = { sid -> addToPlaylist = listOf(sid) },
                showLyrics = { sid, title -> lyricsFor = sid to title },
                toggleFavorite = { sid -> playerVm.toggleFavorite(sid) },
                goToAlbum = { albumId, title -> goTo(MainTab.Albums, LibDest.Album(albumId, title)) },
                goToArtist = { personId, name -> goTo(MainTab.Artists, LibDest.Person(personId, name, io.github.mario2712.dropcrate.data.db.PersonRole.ARTIST)) },
                goToFolder = { path -> if (path.isEmpty()) { stacks.remove(MainTab.Folders); scope.launch { pagerState.switchTo(MainTab.Folders.ordinal) } } else goTo(MainTab.Folders, LibDest.Folder(path)) },
                editTags = { sid -> tagVm.open(listOf(sid)) },
            ),
            onDismiss = { songSheet = null },
        )
    }
    lyricsFor?.let { (id, title) ->
        LyricsDialog(title = title, songId = id, load = playerVm::lyrics, onDismiss = { lyricsFor = null })
    }
    TagEditorScreen(tagVm) { result ->
        scope.launch {
            snackbar.showSnackbar(
                if (result.failed.isEmpty()) {
                    "Tags gespeichert (${result.saved} Titel)" + if (result.queued > 0) " · ${result.queued} Dropbox-Upload(s) folgen" else ""
                } else {
                    "${result.failed.size} Titel konnten nicht gespeichert werden"
                },
            )
        }
    }
    genreToCollection?.let { (id, name) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { genreToCollection = null },
            title = { Text("„$name“ in Sammlung umwandeln?") },
            text = { Text("Bei allen Titeln mit diesem Genre wird „$name“ aus dem Genre entfernt und als Sammlung (Tag „Grouping“) eingetragen. Die Dateien werden dabei neu geschrieben.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    genreToCollection = null
                    tagVm.genreToCollection(id, name) { r ->
                        scope.launch {
                            snackbar.showSnackbar(
                                (if (r.failed.isEmpty()) "${r.saved} Titel umgestellt" else "${r.saved} umgestellt, ${r.failed.size} fehlgeschlagen") +
                                    if (r.queued > 0) " · ${r.queued} Dropbox-Upload(s) folgen" else "",
                            )
                        }
                    }
                }) { Text("Umwandeln") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { genreToCollection = null }) { Text("Abbrechen") } },
        )
    }
    saveQueue?.let { (name, ids) ->
        NameDialog("Warteschlange als Playlist speichern", name, onDismiss = { saveQueue = null }) { newName ->
            saveQueue = null
            scope.launch {
                vm.createPlaylist(newName, ids)
                snackbar.showSnackbar("Wiedergabeliste gespeichert")
            }
        }
    }
    } // CompositionLocalProvider
}

private val LIBRARY_TABS = setOf(MainTab.Folders, MainTab.Albums, MainTab.Artists, MainTab.Genres, MainTab.Playlists, MainTab.Search)

@Composable
private fun BottomTabBar(
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Indikator über dem aktiven Tab (wie Musicolet)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(3.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Wechselt den Tab sofort (wie Musicolet). Eine Animation würde während des Gleitens die Tab-Seiten samt Listen
 * aufbauen und ruckeln.
 */
suspend fun androidx.compose.foundation.pager.PagerState.switchTo(page: Int) {
    if (page != currentPage) scrollToPage(page)
}
