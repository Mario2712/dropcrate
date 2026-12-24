package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.queue.QueueSource
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

fun SmartList.icon(): ImageVector = when (this) {
    SmartList.ALL -> Icons.Filled.LibraryMusic
    SmartList.FAVORITES -> Icons.Filled.Favorite
    SmartList.RECENTLY_ADDED -> Icons.Filled.NewReleases
    SmartList.RECENTLY_PLAYED -> Icons.Filled.History
    SmartList.MOST_PLAYED -> Icons.Filled.LocalFireDepartment
    SmartList.NEVER_PLAYED -> Icons.Filled.Block
    SmartList.FORGOTTEN -> Icons.Filled.HourglassBottom
    SmartList.OFTEN_SKIPPED -> Icons.Filled.SkipNext
    SmartList.NEW_DISCOVERIES -> Icons.Filled.AutoAwesome
}

/** Playlists-Tab: automatische Listen oben, darunter eigene Playlists (wie Musicolet). */
@Composable
fun PlaylistsTab(vm: LibraryViewModel, actions: LibraryActions) {
    val playlists by vm.playlistRows.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize()) {
        item { NamedItem("Statistiken", null, Icons.Filled.BarChart) { actions.navigate(LibDest.Stats) } }
        items(SmartList.entries) { kind ->
            NamedItem(kind.label, null, kind.icon()) { actions.navigate(LibDest.Smart(kind)) }
        }
        item { SectionTitle("Ihre Wiedergabelisten") }
        items(playlists, key = { it.playlistId }) { p ->
            NamedItem(p.name, songCountLabel(p.songCount), Icons.AutoMirrored.Filled.PlaylistPlay) {
                actions.navigate(LibDest.Playlist(p.playlistId, p.name))
            }
        }
        item {
            OutlinedButton(onClick = { creating = true }, modifier = Modifier.padding(16.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("  Neue Wiedergabeliste")
            }
        }
    }
    if (creating) {
        NameDialog("Neue Wiedergabeliste", "", onDismiss = { creating = false }) { name ->
            creating = false
            scope.launch {
                val id = vm.createPlaylist(name)
                actions.navigate(LibDest.Playlist(id, name.ifBlank { "Neue Wiedergabeliste" }))
            }
        }
    }
}

@Composable
fun SmartListDetail(vm: LibraryViewModel, dest: LibDest.Smart, actions: LibraryActions) {
    val allSongs by remember(dest.kind) { vm.smartList(dest.kind) }.collectAsStateWithLifecycle(emptyList())
    // Favoriten: Umschalter „Musik | Soundtracks | Alle“ wie in Alben/Interpreten/Genres (gleiche Einstellung)
    val withArea = dest.kind == SmartList.FAVORITES
    val area by vm.libraryArea.collectAsStateWithLifecycle()
    val folders by vm.soundtrackFolders.collectAsStateWithLifecycle()
    val songs = remember(allSongs, area, folders, withArea) {
        if (!withArea || area == LibraryArea.ALL || folders.isEmpty()) allSongs
        else {
            val set = folders.map { it.lowercase() }.toSet()
            fun soundtrack(path: String?) = path?.substringBefore('/', "")?.lowercase()?.let { it in set } == true
            allSongs.filter { soundtrack(it.relativePath) == (area == LibraryArea.SOUNDTRACKS) }
        }
    }
    val source = QueueSource(QueueSourceType.SMART_LIST, dest.kind.name, dest.kind.label)
    val ids = songs.map { it.songId }
    RegisterSelectable(ids)
    Column(Modifier.fillMaxSize()) {
        DetailHeader(dest.kind.label, subtitle = songSummary(songs.size, songs.sumOf { it.durationMs }), onBack = actions.back)
        if (withArea) AreaRow(vm)
        if (songs.isEmpty()) {
            EmptyHint(
                when (dest.kind) {
                    SmartList.FAVORITES if allSongs.isNotEmpty() ->
                        if (area == LibraryArea.SOUNDTRACKS) "Noch keine Soundtrack-Favoriten." else "Noch keine Favoriten außerhalb der Soundtracks."
                    SmartList.FAVORITES -> "Noch keine Favoriten. Tippe im Wiedergabe-Tab auf das Herz."
                    SmartList.RECENTLY_PLAYED, SmartList.MOST_PLAYED -> "Noch nichts gespielt."
                    SmartList.FORGOTTEN -> "Keine Titel, die früher oft gespielt wurden und seit über 3 Monaten nicht mehr liefen."
                    SmartList.OFTEN_SKIPPED -> "Keine Titel, die öfter übersprungen als gehört wurden (mind. 3×)."
                    SmartList.NEW_DISCOVERIES -> "Diesen Monat noch keine Titel zum ersten Mal gehört."
                    else -> "Keine Titel."
                },
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "play-all") { PlayAllBar(ids.size, { actions.onPlayAll(source, ids, false) }, { actions.onPlayAll(source, ids, true) }) }
                itemsIndexed(songs, key = { _, s -> s.songId }) { index, song ->
                    SongItem(
                        title = song.title,
                        relativePath = song.relativePath,
                        subtitle = listOfNotNull(song.artistDisplay, song.albumTitle).joinToString(" · "),
                        durationMs = song.durationMs,
                        cover = vm.coverFile(song.coverKey),
                        showCover = true,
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

/** Eigene Playlist: Einträge per Griff sortierbar; nicht verfügbare Titel ausgegraut (PLS-02). */
@Composable
fun PlaylistDetail(vm: LibraryViewModel, dest: LibDest.Playlist, actions: LibraryActions) {
    val entries by remember(dest.playlistId) { vm.playlistEntries(dest.playlistId) }.collectAsStateWithLifecycle(emptyList())
    val name = vm.playlistRows.collectAsStateWithLifecycle().value.firstOrNull { it.playlistId == dest.playlistId }?.name ?: dest.name
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val local = remember(entries) { entries.toMutableStateList() }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        local.add(to.index, local.removeAt(from.index))
        vm.movePlaylistEntry(dest.playlistId, from.index, to.index)
    }
    val source = QueueSource(QueueSourceType.PLAYLIST, dest.playlistId.toString(), name)
    RegisterSelectable(local.map { it.songId }.distinct())

    Column(Modifier.fillMaxSize()) {
        Box {
            DetailHeader(name, subtitle = "Wiedergabeliste · ${songSummary(local.size, local.sumOf { it.durationMs })}", onBack = actions.back)
            Row(Modifier.align(Alignment.CenterEnd)) {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Optionen") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Umbenennen") }, onClick = { menuOpen = false; renaming = true })
                    DropdownMenuItem(text = { Text("Löschen") }, onClick = { menuOpen = false; confirmDelete = true })
                }
            }
        }
        if (local.isEmpty()) {
            EmptyHint("Noch leer. Füge Titel über „⋯“ → „Playlist“ hinzu oder markiere mehrere (lang drücken).")
        } else {
            // Außerhalb der Liste, damit die Positionen beim Verschieben stimmen
            val playable = local.filter { it.available }.map { it.songId }
            PlayAllBar(playable.size, { actions.onPlayAll(source, playable, false) }, { actions.onPlayAll(source, playable, true) })
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                itemsIndexed(local, key = { _, e -> "${e.position}:${e.songId}" }) { index, e ->
                    ReorderableItem(reorderState, key = "${e.position}:${e.songId}") { _ ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().alpha(if (e.available) 1f else 0.4f)) {
                            Box(Modifier.weight(1f)) {
                                SongItem(
                                    title = e.title,
                                    relativePath = e.relativePath,
                                    subtitle = (listOfNotNull(e.artistDisplay, e.albumTitle) + listOfNotNull("nicht verfügbar".takeIf { !e.available }))
                                        .joinToString(" · ").ifEmpty { null },
                                    durationMs = e.durationMs,
                                    cover = vm.coverFile(e.coverKey),
                                    showCover = true,
                                    songId = e.songId,
                                    onLongClick = actions.songSheet(
                                        e.songId,
                                        listOf(SheetAction("Aus Playlist entfernen", Icons.Filled.RemoveCircleOutline) { vm.removeFromPlaylist(dest.playlistId, index) }),
                                    ),
                                    onClick = {
                                        if (e.available) {
                                            val available = local.filter { it.available }
                                            actions.onPlay(source, available.map { it.songId }, available.indexOf(e).coerceAtLeast(0))
                                        }
                                    },
                                )
                            }
                            IconButton(onClick = {}, modifier = Modifier.draggableHandle()) {
                                Icon(Icons.Filled.DragHandle, contentDescription = "Verschieben")
                            }
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog("Wiedergabeliste umbenennen", name, onDismiss = { renaming = false }) {
            vm.renamePlaylist(dest.playlistId, it); renaming = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("„$name“ löschen?") },
            text = { Text("Die Wiedergabeliste wird gelöscht. Die Musikdateien bleiben unverändert.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deletePlaylist(dest.playlistId); actions.back() }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }
}

/** Auswahl „Zu Playlist hinzufügen“ inkl. neuer Playlist. */
@Composable
fun AddToPlaylistDialog(vm: LibraryViewModel, songIds: List<String>, onDone: (message: String) -> Unit, onDismiss: () -> Unit) {
    val playlists by vm.playlistRows.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zu Playlist hinzufügen") },
        text = {
            LazyColumn {
                item {
                    NamedItem("Neue Wiedergabeliste …", null, Icons.Filled.Add) { creating = true }
                }
                items(playlists, key = { it.playlistId }) { p ->
                    NamedItem(p.name, songCountLabel(p.songCount), Icons.AutoMirrored.Filled.PlaylistPlay) {
                        scope.launch {
                            val r = vm.addToPlaylist(p.playlistId, songIds)
                            onDone(
                                when {
                                    r.added == 0 -> "Bereits in „${p.name}“ enthalten"
                                    r.alreadyContained > 0 -> "${r.added} hinzugefügt, ${r.alreadyContained} bereits enthalten"
                                    else -> "Zu „${p.name}“ hinzugefügt"
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
    if (creating) {
        NameDialog("Neue Wiedergabeliste", "", onDismiss = { creating = false }) { name ->
            creating = false
            scope.launch {
                vm.createPlaylist(name, songIds)
                onDone("Wiedergabeliste „${name.ifBlank { "Neue Wiedergabeliste" }}“ erstellt")
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it.replace('\n', ' ') }, singleLine = false, maxLines = 3, label = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
