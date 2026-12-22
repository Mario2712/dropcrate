package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.queue.QueueSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.LibraryMusic
import io.github.mario2712.dropcrate.data.db.AlbumRow
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.library.FolderTree
import io.github.mario2712.dropcrate.util.NaturalOrderComparator

// ---------- Ordner ----------

@Composable
fun FoldersTab(vm: LibraryViewModel, path: String, actions: LibraryActions) {
    val all by vm.folderSongs.collectAsStateWithLifecycle()
    val listing = remember(all, path) { FolderTree.listing(all, path) }
    var query by rememberSaveable(path) { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        if (path.isNotEmpty()) {
            DetailHeader(
                FolderTree.displayName(path),
                subtitle = if (listing.songs.isEmpty()) path else songSummary(listing.songs.size, listing.songs.sumOf { it.durationMs }),
                onBack = actions.back,
                menu = listOf("Alle Titel im Ordner bearbeiten" to { actions.onEditTags(listing.songs.map { it.songId }) }) +
                    (
                        if (listing.folders.isEmpty()) emptyList()
                        else {
                            // Ordner samt Unterordnern, z. B. ein Interpreten-Ordner mit allen Alben
                            val src = QueueSource(QueueSourceType.FOLDER, "$path/**", FolderTree.displayName(path) + " (inkl. Unterordner)")
                            fun allIds() = FolderTree.songsRecursive(all, path).map { it.songId }
                            listOf(
                                "Inkl. Unterordner abspielen" to { actions.onPlayAll(src, allIds(), false) },
                                "Inkl. Unterordner zufällig" to { actions.onPlayAll(src, allIds(), true) },
                            )
                        }
                    ) +
                    rememberTransferMenu(vm, listing.songs.map { it.songId }),
            )
        }
        FilterBar<Unit>(query, { query = it }, placeholder = "Ordner durchsuchen …")
        val folders = listing.folders.filterBy(query) { it.name }
        val songs = listing.songs.filterBy(query) { (FolderTree.displayTitle(it.title, it.relativePath) ?: "") + " " + it.artistDisplay.orEmpty() }
        RegisterSelectable(songs.map { it.songId })
        RegisterSelectableGroups(folders.map { GroupKeys.folder(it.path) to it.name })
        if (folders.isEmpty() && songs.isEmpty()) {
            EmptyHint(if (all.isEmpty()) "Noch keine Musik gefunden." else "Keine Treffer.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                if (songs.isNotEmpty()) {
                    item(key = "play-all") {
                        val src = QueueSource(QueueSourceType.FOLDER, path, FolderTree.displayName(path))
                        val ids = songs.map { it.songId }
                        PlayAllBar(ids.size, { actions.onPlayAll(src, ids, false) }, { actions.onPlayAll(src, ids, true) })
                    }
                }
                items(folders, key = { "f:" + it.path }) { folder ->
                    NamedItem(folder.name, songCountLabel(folder.songCount), Icons.Filled.Folder, selectKey = GroupKeys.folder(folder.path)) {
                        actions.navigate(LibDest.Folder(folder.path))
                    }
                }
                itemsIndexed(songs, key = { _, s -> "s:" + s.relativePath }) { index, song ->
                    SongItem(
                        title = song.title,
                        relativePath = song.relativePath,
                        subtitle = song.artistDisplay,
                        durationMs = song.durationMs,
                        leading = song.trackNo?.toString(),
                        remote = song.onlyDropbox,
                        cached = song.cached,
                        songId = song.songId,
                        onLongClick = actions.songSheet(song.songId),
                        onClick = {
                            actions.onPlay(
                                QueueSource(QueueSourceType.FOLDER, path, FolderTree.displayName(path)),
                                songs.map { it.songId },
                                index,
                            )
                        },
                    )
                }
            }
        }
    }
}

// ---------- Alben ----------

enum class AlbumSort(val label: String) { TITLE("Titel"), ARTIST("Album-Künstler"), YEAR("Jahr") }

fun sortAlbums(albums: List<AlbumRow>, sort: AlbumSort): List<AlbumRow> = when (sort) {
    AlbumSort.TITLE -> albums.sortedWith(compareBy(NaturalOrderComparator) { it.title })
    AlbumSort.ARTIST -> albums.sortedWith(
        compareBy<AlbumRow, String>(NaturalOrderComparator) { it.albumArtistDisplay }.thenBy { it.year ?: Int.MAX_VALUE }.thenBy { it.title },
    )
    AlbumSort.YEAR -> albums.sortedWith(compareBy<AlbumRow> { it.year ?: Int.MAX_VALUE }.thenBy { it.title.lowercase() })
}

/** Alben chronologisch (NAV-05b): nach Jahr, ohne Jahr ans Ende, dann Titel. */
fun chronological(albums: List<AlbumRow>) = sortAlbums(albums, AlbumSort.YEAR)

@Composable
fun AlbumsTab(vm: LibraryViewModel, actions: LibraryActions) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val comp by vm.compilations.collectAsStateWithLifecycle()
    val singles by vm.singleTracks.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(AlbumSort.TITLE) }
    var kind by rememberSaveable { mutableStateOf(AlbumKind.ALL) }
    Column(Modifier.fillMaxSize()) {
        AreaRow(vm)
        ChipRow(AlbumKind.entries.map { it to it.label }, kind) { kind = it }
        FilterBar(query, { query = it }, "Alben durchsuchen …", AlbumSort.entries.map { it to it.label }, sort, { sort = it }, onShuffleAll = actions.onShuffleAll)
        val shown = remember(albums, query, sort, kind, comp, singles) {
            val byKind = when (kind) {
                AlbumKind.ALL -> albums
                AlbumKind.ALBUMS -> albums.filterNot { comp.isCompilationArtist(it.albumArtistDisplay) || singles.isSinglesAlbum(it.title) }
                AlbumKind.COMPILATIONS -> albums.filter { comp.isCompilationArtist(it.albumArtistDisplay) }
                AlbumKind.SINGLES -> albums.filter { singles.isSinglesAlbum(it.title) }
            }
            sortAlbums(byKind.filterBy(query) { it.title + " " + it.albumArtistDisplay }, sort)
        }
        AlbumGrid(vm, shown, actions, emptyText = if (albums.isEmpty()) "Noch keine Alben." else "Keine Treffer.")
    }
}

/** Filter im Alben-Tab: Kompilationen (Album-Künstler z. B. „Various Artists“) getrennt von normalen Alben. */
enum class AlbumKind(val label: String) { ALL("Alle"), ALBUMS("Alben"), COMPILATIONS("Kompilationen"), SINGLES("Einzeltitel") }

/** Alle Kompilationen (Eintrag „Kompilationen“ bei den Album-Künstlern). */
@Composable
fun CompilationsDetail(vm: LibraryViewModel, actions: LibraryActions) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val comp by vm.compilations.collectAsStateWithLifecycle()
    val shown = remember(albums, comp) {
        albums.filter { comp.isCompilationArtist(it.albumArtistDisplay) }.sortedWith(compareBy(NaturalOrderComparator) { it.title })
    }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Kompilationen", subtitle = if (shown.size == 1) "1 Album" else "${shown.size} Alben", onBack = actions.back)
        AlbumGrid(vm, shown, actions, emptyText = "Keine Kompilationen.")
    }
}

@Composable
fun AlbumGrid(vm: LibraryViewModel, albums: List<AlbumRow>, actions: LibraryActions, emptyText: String = "Keine Alben.") {
    if (albums.isEmpty()) {
        EmptyHint(emptyText)
        return
    }
    val comp by vm.compilations.collectAsStateWithLifecycle()
    val singles by vm.singleTracks.collectAsStateWithLifecycle()
    RegisterSelectableGroups(albums.map { GroupKeys.album(it.albumId) to it.title })
    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.fillMaxSize()) {
        items(albums, key = { it.albumId }) { album ->
            AlbumTile(
                title = album.title,
                subtitle = listOfNotNull(albumArtistLabel(album.albumArtistDisplay, comp), album.year?.toString()).joinToString(" · "),
                cover = vm.coverFile(album.coverKey),
                placeholder = albumPlaceholder(album, singles),
                selectKey = GroupKeys.album(album.albumId),
                onClick = { actions.navigate(LibDest.Album(album.albumId, album.title)) },
            )
        }
    }
}

// ---------- Interpreten ----------

enum class NamedSort(val label: String) { NAME("Name"), COUNT("Anzahl Titel") }

private val ROLE_CHIPS = listOf(
    PersonRole.ARTIST to "Interpreten",
    PersonRole.ALBUM_ARTIST to "Album-Künstler",
    PersonRole.COMPOSER to "Komponisten",
)

@Composable
fun ArtistsTab(vm: LibraryViewModel, actions: LibraryActions) {
    var role by rememberSaveable { mutableStateOf(PersonRole.ALBUM_ARTIST) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(NamedSort.NAME) }
    val allPersons by remember(role) { vm.persons(role) }.collectAsStateWithLifecycle(emptyList())
    val comp by vm.compilations.collectAsStateWithLifecycle()
    // Album-Künstler wie „Various Artists“ erscheinen gesammelt als „Kompilationen“ am Ende der Liste.
    val compilationSongs = if (role == PersonRole.ALBUM_ARTIST) allPersons.filter { comp.isCompilationArtist(it.name) }.sumOf { it.songCount } else 0
    val hideGuests by vm.hideGuestOnlyArtists.collectAsStateWithLifecycle()
    val persons = remember(allPersons, comp, role, hideGuests) {
        when (role) {
            PersonRole.ALBUM_ARTIST -> allPersons.filterNot { comp.isCompilationArtist(it.name) }
            // Optional: Interpreten ausblenden, die nur als Gast (feat.) vorkommen
            PersonRole.ARTIST -> if (hideGuests) allPersons.filterNot { it.guestOnly } else allPersons
            else -> allPersons
        }
    }
    Column(Modifier.fillMaxSize()) {
        AreaRow(vm)
        ChipRow(ROLE_CHIPS, role) { role = it }
        val label = ROLE_CHIPS.first { it.first == role }.second
        FilterBar(query, { query = it }, "$label durchsuchen …", NamedSort.entries.map { it to it.label }, sort, { sort = it }, onShuffleAll = actions.onShuffleAll)
        val shown = remember(persons, query, sort) {
            val f = persons.filterBy(query) { it.name }
            if (sort == NamedSort.COUNT) f.sortedByDescending { it.songCount } else f
        }
        RegisterSelectableGroups(shown.map { GroupKeys.person(role, it.id) to it.name })
        if (shown.isEmpty() && compilationSongs == 0) {
            EmptyHint(if (persons.isEmpty()) "Keine Einträge." else "Keine Treffer.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { p ->
                    NamedItem(p.name, songCountLabel(p.songCount), selectKey = GroupKeys.person(role, p.id)) { actions.navigate(LibDest.Person(p.id, p.name, role)) }
                }
                if (compilationSongs > 0 && query.isBlank()) {
                    item(key = "compilations") {
                        NamedItem("Kompilationen", songCountLabel(compilationSongs), Icons.Filled.LibraryMusic) { actions.navigate(LibDest.Compilations) }
                    }
                }
            }
        }
    }
}

// ---------- Genres & Sammlungen ----------

enum class GenreMode(val label: String) { GENRES("Genres"), COLLECTIONS("Sammlungen") }

@Composable
fun GenresTab(vm: LibraryViewModel, actions: LibraryActions) {
    var mode by rememberSaveable { mutableStateOf(GenreMode.GENRES) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(NamedSort.NAME) }
    val genres by vm.genres.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()
    val source = if (mode == GenreMode.GENRES) genres else collections
    Column(Modifier.fillMaxSize()) {
        AreaRow(vm)
        ChipRow(GenreMode.entries.map { it to it.label }, mode) { mode = it }
        FilterBar(query, { query = it }, "${mode.label} durchsuchen …", NamedSort.entries.map { it to it.label }, sort, { sort = it }, onShuffleAll = actions.onShuffleAll)
        val shown = remember(source, query, sort) {
            val f = source.filterBy(query) { it.name }
            if (sort == NamedSort.COUNT) f.sortedByDescending { it.songCount } else f
        }
        RegisterSelectableGroups(shown.map { (if (mode == GenreMode.GENRES) GroupKeys.genre(it.id) else GroupKeys.collection(it.id)) to it.name })
        if (shown.isEmpty()) {
            EmptyHint(
                when {
                    source.isNotEmpty() -> "Keine Treffer."
                    mode == GenreMode.COLLECTIONS -> "Noch keine Sammlungen. Sammlungen werden im Tag \"Grouping\" gespeichert."
                    else -> "Keine Genres."
                },
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { g ->
                    NamedItem(
                        g.name, songCountLabel(g.songCount),
                        selectKey = if (mode == GenreMode.GENRES) GroupKeys.genre(g.id) else GroupKeys.collection(g.id),
                    ) {
                        actions.navigate(
                            if (mode == GenreMode.GENRES) LibDest.Genre(g.id, g.name) else LibDest.Collection(g.id, g.name),
                        )
                    }
                }
            }
        }
    }
}

/** Anzeige des Album-Künstlers; Kompilationen als „Verschiedene Interpreten“. */
fun albumArtistLabel(albumArtist: String, comp: io.github.mario2712.dropcrate.data.library.Compilations): String? = when {
    albumArtist.isEmpty() -> null
    comp.isCompilationArtist(albumArtist) -> io.github.mario2712.dropcrate.data.library.Compilations.DISPLAY
    else -> io.github.mario2712.dropcrate.data.tags.MultiValueSplitter.displayNames(albumArtist)
}

/** Platzhalter ohne Cover: bei Einzeltitel-Hüllen die Jahreszahl. */
fun albumPlaceholder(album: AlbumRow, singles: io.github.mario2712.dropcrate.data.library.SingleTracks): String? =
    if (singles.isSinglesAlbum(album.title)) io.github.mario2712.dropcrate.data.library.SingleTracks.yearOf(album.title, album.year)?.toString() ?: album.title
    else null


/**
 * Umschalter „Musik | Soundtracks | Alle“ oben in Alben, Interpreten und Genres. Die Wahl gilt in allen drei Tabs
 * und bleibt gespeichert. Soundtracks = Titel in den eingestellten Ordnern (Mehr → Bibliothek → Soundtracks).
 */
@Composable
fun AreaRow(vm: LibraryViewModel) {
    val folders by vm.soundtrackFolders.collectAsStateWithLifecycle()
    if (folders.isEmpty()) return
    val area by vm.libraryArea.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        LibraryArea.entries.forEach { a ->
            val selected = a == area
            androidx.compose.material3.Surface(
                onClick = { vm.setLibraryArea(a) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = if (selected) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (selected) androidx.compose.material3.MaterialTheme.colorScheme.onPrimary else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            ) {
                androidx.compose.material3.Text(
                    a.label,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}
