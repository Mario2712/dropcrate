package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.queue.QueueSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.AlbumRow
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.SongRow

@Composable
fun AlbumDetail(vm: LibraryViewModel, dest: LibDest.Album, actions: LibraryActions) {
    val songs by remember(dest.albumId) { vm.songsOfAlbum(dest.albumId) }.collectAsStateWithLifecycle(emptyList())
    val album = vm.allAlbums.collectAsStateWithLifecycle().value.firstOrNull { it.albumId == dest.albumId }
    val totalMs = songs.sumOf { it.durationMs }
    // Fehlende CD-Nummer zählt als CD 1
    val multiDisc = songs.map { it.discNo ?: 1 }.distinct().size > 1
    RegisterSelectable(songs.map { it.songId })
    val hasOwn by remember(dest.albumId) { vm.albumHasOwnSongs(dest.albumId) }.collectAsStateWithLifecycle(true)
    var infoOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            dest.title, onBack = actions.back,
            menu = listOf("Alle Titel bearbeiten" to { actions.onEditTags(songs.map { it.songId }) }) +
                (if (!hasOwn && album != null) listOf("Album-Infos" to { infoOpen = true }) else emptyList()) +
                rememberTransferMenu(vm, songs.map { it.songId }),
        )
        if (infoOpen && album != null) AlbumInfoDialog(vm, album, songs) { infoOpen = false }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    CoverImage(vm.coverFile(album?.coverKey), size = 140.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(dest.title, style = MaterialTheme.typography.titleMedium)
                        val comp by vm.compilations.collectAsStateWithLifecycle()
                        album?.albumArtistDisplay?.let { albumArtistLabel(it, comp) }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            listOfNotNull(album?.year?.toString(), songCountLabel(songs.size), formatTotalDuration(totalMs).takeIf { totalMs > 0 }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            var lastDisc: Int? = null
            val source = QueueSource(QueueSourceType.ALBUM, dest.albumId.toString(), dest.title)
            val ids = songs.map { it.songId }
            item(key = "play-all") { PlayAllBar(ids.size, { actions.onPlayAll(source, ids, false) }, { actions.onPlayAll(source, ids, true) }) }
            songs.forEachIndexed { index, song ->
                val disc = song.discNo ?: 1
                if (multiDisc && disc != lastDisc) {
                    lastDisc = disc
                    item(key = "disc-$disc") { SectionTitle("CD $disc") }
                }
                item(key = song.songId) {
                    SongItem(
                        title = song.title,
                        relativePath = song.relativePath,
                        subtitle = song.artistDisplay.takeIf { it != io.github.mario2712.dropcrate.data.tags.MultiValueSplitter.displayNames(album?.albumArtistDisplay) },
                        durationMs = song.durationMs,
                        leading = song.trackNo?.toString(),
                        remote = song.onlyDropbox,
                        cached = song.cached,
                        songId = song.songId,
                        onLongClick = actions.songSheet(song.songId),
                        onClick = { actions.onPlay(source, ids, index) },
                    )
                }
            }
        }
    }
}

@Composable
fun GenreDetail(vm: LibraryViewModel, dest: LibDest.Genre, actions: LibraryActions) {
    val songs by remember(dest.genreId) { vm.songsOfGenre(dest.genreId) }.collectAsStateWithLifecycle(emptyList())
    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            dest.name, subtitle = "Genre · ${songSummary(songs.size, songs.sumOf { it.durationMs })}", onBack = actions.back,
            menu = listOf(
                "Alle Titel bearbeiten" to { actions.onEditTags(songs.map { it.songId }) },
                "In Sammlung umwandeln …" to { actions.onGenreToCollection(dest.genreId, dest.name) },
            ),
        )
        SongList(vm, songs, QueueSource(QueueSourceType.GENRE, dest.genreId.toString(), dest.name), actions)
    }
}

@Composable
fun CollectionDetail(vm: LibraryViewModel, dest: LibDest.Collection, actions: LibraryActions) {
    val albums by remember(dest.collectionId) { vm.albumsOfCollection(dest.collectionId) }.collectAsStateWithLifecycle(emptyList())
    val songs by remember(dest.collectionId) { vm.songsOfCollection(dest.collectionId) }.collectAsStateWithLifecycle(emptyList())
    val source = QueueSource(QueueSourceType.COLLECTION, dest.collectionId.toString(), dest.name)
    AlbumsAndSongs(vm, dest.name, "Sammlung · ${songSummary(songs.size, songs.sumOf { it.durationMs })}", chronological(albums), songs, source, actions)
}

/** Kopf mit chronologischer Album-Leiste und darunter alle Titel. */
@Composable
private fun AlbumsAndSongs(
    vm: LibraryViewModel,
    title: String,
    subtitle: String,
    albums: List<AlbumRow>,
    songs: List<SongRow>,
    source: QueueSource,
    actions: LibraryActions,
    compilationAlbums: List<AlbumRow> = emptyList(),
    guestAlbums: List<AlbumRow> = emptyList(),
    singlesTile: SinglesTile? = null,
) {
    val ids = songs.map { it.songId }
    RegisterSelectable(ids)
    Column(Modifier.fillMaxSize()) {
        DetailHeader(title, subtitle = subtitle, onBack = actions.back, menu = listOf("Alle Titel bearbeiten" to { actions.onEditTags(ids) }))
        LazyColumn(Modifier.fillMaxSize()) {
            if (albums.isNotEmpty() || singlesTile != null) {
                item { SectionTitle("Alben") }
                item { AlbumStrip(vm, albums, actions, singlesTile) }
            }
            if (guestAlbums.isNotEmpty()) {
                item { SectionTitle("Gastauftritte") }
                item { AlbumStrip(vm, guestAlbums, actions) }
            }
            if (compilationAlbums.isNotEmpty()) {
                item { SectionTitle("Auf Kompilationen") }
                item { AlbumStrip(vm, compilationAlbums, actions) }
            }
            item { SectionTitle("Titel") }
            item(key = "play-all") { PlayAllBar(ids.size, { actions.onPlayAll(source, ids, false) }, { actions.onPlayAll(source, ids, true) }) }
            itemsIndexed(songs, key = { _, s -> s.songId }) { index, song -> SongRowItem(vm, song, actions.songSheet(song.songId)) { actions.onPlay(source, ids, index) } }
        }
    }
}

@Composable
fun SongList(vm: LibraryViewModel, songs: List<SongRow>, source: QueueSource, actions: LibraryActions) {
    val ids = songs.map { it.songId }
    RegisterSelectable(ids)
    if (songs.isEmpty()) {
        EmptyHint("Keine Titel.")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "play-all") { PlayAllBar(ids.size, { actions.onPlayAll(source, ids, false) }, { actions.onPlayAll(source, ids, true) }) }
        itemsIndexed(songs, key = { _, s -> s.songId }) { index, song -> SongRowItem(vm, song, actions.songSheet(song.songId)) { actions.onPlay(source, ids, index) } }
    }
}

@Composable
fun SongRowItem(vm: LibraryViewModel, song: SongRow, onLongClick: () -> Unit, onClick: () -> Unit) {
    SongItem(
        title = song.title,
        relativePath = song.relativePath,
        subtitle = listOfNotNull(song.artistDisplay, song.albumTitle).joinToString(" · "),
        durationMs = song.durationMs,
        cover = vm.coverFile(song.coverKey),
        showCover = true,
        remote = song.onlyDropbox,
        cached = song.cached,
        onLongClick = onLongClick,
        songId = song.songId,
        onClick = onClick,
    )
}

@Composable
fun AlbumStrip(vm: LibraryViewModel, albums: List<AlbumRow>, actions: LibraryActions, trailing: SinglesTile? = null) {
    val singles by vm.singleTracks.collectAsStateWithLifecycle()
    LazyRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        items(albums, key = { it.albumId }) { album ->
            Column(Modifier.width(140.dp)) {
                AlbumTile(
                    title = album.title,
                    subtitle = album.year?.toString() ?: "",
                    cover = vm.coverFile(album.coverKey),
                    placeholder = albumPlaceholder(album, singles),
                    onClick = { actions.navigate(LibDest.Album(album.albumId, album.title)) },
                )
            }
        }
        if (trailing != null) {
            item(key = "singles") {
                Column(Modifier.width(140.dp)) {
                    AlbumTile(
                        title = trailing.label,
                        subtitle = listOfNotNull(trailing.years, songCountLabel(trailing.songCount)).joinToString(" · "),
                        cover = null,
                        placeholder = trailing.years ?: "♪",
                        onClick = trailing.onClick,
                    )
                }
            }
        }
    }
}

/** Zusammengefasste Kachel für alle Einzeltitel-Hüllen eines Künstlers. */
class SinglesTile(val label: String, val years: String?, val songCount: Int, val onClick: () -> Unit)

/** Alle Einzeltitel-Hüllen eines Künstlers in einer Liste, nach Jahr gegliedert. */
@Composable
fun ArtistSinglesDetail(vm: LibraryViewModel, dest: LibDest.ArtistSingles, actions: LibraryActions) {
    val albums by remember(dest) { vm.albumsOfPerson(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyList())
    val allSongs by remember(dest) { vm.songsOfPerson(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyList())
    val singles by vm.singleTracks.collectAsStateWithLifecycle()
    val comp by vm.compilations.collectAsStateWithLifecycle()
    val person = LibDest.Person(dest.personId, dest.name, dest.role)
    val titles = remember(albums, singles, comp) { groupPersonAlbums(albums, person, comp, singles).singles.map { it.title.trim().lowercase() }.toSet() }
    val byYear = remember(allSongs, titles) {
        allSongs.filter { it.albumTitle?.trim()?.lowercase() in titles }
            .groupBy { io.github.mario2712.dropcrate.data.library.SingleTracks.yearOf(it.albumTitle, it.year) }
            .toSortedMap(nullsLast(naturalOrder()))
    }
    val ordered = byYear.values.flatten()
    val ids = ordered.map { it.songId }
    RegisterSelectable(ids)
    val source = QueueSource(QueueSourceType.ARTIST, "singles-${dest.personId}", "${dest.name} – ${singles.label}")
    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            singles.label, subtitle = "${dest.name} · ${songSummary(ordered.size, ordered.sumOf { it.durationMs })}", onBack = actions.back,
            menu = listOf("Alle Titel bearbeiten" to { actions.onEditTags(ids) }),
        )
        if (ordered.isEmpty()) {
            EmptyHint("Keine Titel.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "play-all") { PlayAllBar(ids.size, { actions.onPlayAll(source, ids, false) }, { actions.onPlayAll(source, ids, true) }) }
                var index = 0
                byYear.forEach { (year, songs) ->
                    item(key = "year-$year") { SectionTitle(year?.toString() ?: "Ohne Jahr") }
                    songs.forEach { song ->
                        val i = index++
                        item(key = song.songId) { SongRowItem(vm, song, actions.songSheet(song.songId)) { actions.onPlay(source, ids, i) } }
                    }
                }
            }
        }
    }
}

data class PersonAlbums(
    val own: List<AlbumRow>,
    val guest: List<AlbumRow>,
    val compilations: List<AlbumRow>,
    /** Eigene Einzeltitel-Hüllen („Non-Album Tracks JJJJ“), werden als eine Kachel gezeigt. */
    val singles: List<AlbumRow> = emptyList(),
)

/**
 * Teilt die Alben eines Interpreten auf: eigene (er ist Album-Künstler), Kompilationen und Gastauftritte
 * (Alben anderer Album-Künstler, z. B. Marianne Faithfull auf Metallicas „Reload“). Bei Album-Künstlern zählen alle als eigene.
 */
fun groupPersonAlbums(
    albums: List<AlbumRow>,
    dest: LibDest.Person,
    comp: io.github.mario2712.dropcrate.data.library.Compilations,
    singleTracks: io.github.mario2712.dropcrate.data.library.SingleTracks = io.github.mario2712.dropcrate.data.library.SingleTracks(emptyList()),
): PersonAlbums {
    val base = groupWithoutSingles(albums, dest, comp)
    val (singles, own) = base.own.partition { singleTracks.isSinglesAlbum(it.title) }
    return base.copy(own = own, singles = singles)
}

private fun groupWithoutSingles(albums: List<AlbumRow>, dest: LibDest.Person, comp: io.github.mario2712.dropcrate.data.library.Compilations): PersonAlbums {
    if (dest.role == PersonRole.ALBUM_ARTIST) return PersonAlbums(albums, emptyList(), emptyList())
    val (compilations, rest) = albums.partition { comp.isCompilationArtist(it.albumArtistDisplay) }
    if (dest.role != PersonRole.ARTIST) return PersonAlbums(rest, emptyList(), compilations)
    val name = dest.name.trim().lowercase()
    val (own, guest) = rest.partition { a ->
        a.albumArtistDisplay.isBlank() ||
            a.albumArtistDisplay.split(io.github.mario2712.dropcrate.data.tags.MultiValueSplitter.WRITE_SEPARATOR).any { it.trim().lowercase() == name }
    }
    return PersonAlbums(own, guest, compilations)
}


/**
 * „Album-Infos“ für Alben ohne eigene Datei (z. B. Best-of nur aus „Auch auf Album“-Einträgen): Jahr und Cover,
 * die sonst von den Studioalben übernommen würden.
 */
@Composable
private fun AlbumInfoDialog(vm: LibraryViewModel, album: io.github.mario2712.dropcrate.data.db.AlbumRow, songs: List<SongRow>, onDismiss: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var year by remember { mutableStateOf("") }
    var coverKey by remember { mutableStateOf<String?>(null) }
    var area by remember { mutableStateOf<Int?>(null) }
    androidx.compose.runtime.LaunchedEffect(album.albumId) {
        vm.albumInfo(album.title, album.albumArtistDisplay)?.let { year = it.year?.toString().orEmpty(); coverKey = it.coverKey; area = it.area }
        loaded = true
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> uri?.let { scope.launch { vm.storeCoverImage(it)?.let { k -> coverKey = k } } } }
    val songCovers = remember(songs) { songs.mapNotNull { it.coverKey }.distinct().take(12) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Album-Infos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Dieses Album hat keine eigene Datei. Jahr, Bereich und Cover gelten nur in Dropcrate und sind Teil der Sicherung.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.OutlinedTextField(
                    value = year, onValueChange = { v -> year = v.filter(Char::isDigit).take(4) },
                    label = { Text("Jahr") }, singleLine = true, enabled = loaded,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                )
                Text("Erscheint unter", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "Beiden", LibraryArea.MUSIC.code to "Musik", LibraryArea.SOUNDTRACKS.code to "Soundtracks").forEach { (code, label) ->
                        androidx.compose.material3.FilterChip(selected = area == code, onClick = { area = code }, label = { Text(label) })
                    }
                }
                Text("Cover", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(vm.coverFile(coverKey), size = 72.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        androidx.compose.material3.TextButton(onClick = {
                            picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text("Aus der Galerie") }
                        if (coverKey != null) androidx.compose.material3.TextButton(onClick = { coverKey = null }) { Text("Entfernen") }
                    }
                }
                if (songCovers.isNotEmpty()) {
                    Text("Oder Cover eines Titels übernehmen:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(songCovers.size) { i ->
                            Box(Modifier.clickable { coverKey = songCovers[i] }) { CoverImage(vm.coverFile(songCovers[i]), size = 52.dp) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = loaded, onClick = {
                vm.saveAlbumInfo(album.title, album.albumArtistDisplay, year.toIntOrNull(), coverKey, area)
                onDismiss()
            }) { Text("Speichern") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
