package io.github.mario2712.dropcrate.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.playback.QueueItemUi
import io.github.mario2712.dropcrate.ui.library.EmptyHint
import io.github.mario2712.dropcrate.ui.library.formatDuration
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Warteschlangen-Tab (QUE-05): aktuelle Queue mit Drag & Drop (Griff rechts), Wischen zum Entfernen mit
 * „Rückgängig“, Antippen springt zum Titel. Oben rechts öffnet sich der Warteschlangen-Dialog (QUE-08).
 */
@Composable
fun QueueScreen(
    vm: PlayerViewModel,
    onSaveAsPlaylist: (name: String, songIds: List<String>) -> Unit,
    /** Song-Menü öffnen; [remove] ist gesetzt, wenn der Eintrag entfernt werden darf (nicht der laufende Titel). */
    onMore: (songId: String, remove: (() -> Unit)?) -> Unit = { _, _ -> },
    showUndo: (message: String, undo: () -> Unit) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showQueues by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Lokale Kopie für flüssiges Ziehen; wird bei jeder Änderung vom Player neu übernommen.
    val items = remember(state.items) { state.items.toMutableStateList() }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items.add(to.index, items.removeAt(from.index))
        vm.moveItem(from.index, to.index)
    }

    LaunchedEffect(state.queueId) {
        if (state.currentIndex > 0) listState.scrollToItem((state.currentIndex - 2).coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.queueName ?: "Warteschlange", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (items.isNotEmpty()) {
                    Text(
                        "${state.currentIndex + 1} / ${items.size} · ${formatDuration(items.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (items.isNotEmpty()) {
                IconButton(onClick = { onSaveAsPlaylist(state.queueName ?: "Warteschlange", items.map { it.songId }) }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Als Playlist speichern")
                }
            }
            IconButton(onClick = { showQueues = true }) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Warteschlangen verwalten")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        if (items.isEmpty()) {
            EmptyHint("Die Warteschlange ist leer.")
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                itemsIndexed(items, key = { _, item -> item.mediaId }) { index, item ->
                    ReorderableItem(reorderState, key = item.mediaId) { isDragging ->
                        val current = item.mediaId == state.items.getOrNull(state.currentIndex)?.mediaId
                        val latestIndex by rememberUpdatedState(index)
                        val latestCurrent by rememberUpdatedState(current)
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (value != SwipeToDismissBoxValue.Settled && !latestCurrent) {
                                    val at = latestIndex
                                    val removed = vm.removeItem(at)
                                    if (removed != null) showUndo("„${item.title}“ entfernt") { vm.reinsertItem(at, removed) }
                                    removed != null
                                } else false
                            },
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = !current,
                            enableDismissFromEndToStart = !current,
                            backgroundContent = {
                                Box(
                                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) { Icon(Icons.Filled.Delete, contentDescription = null) }
                            },
                        ) {
                            QueueRow(
                                index = index,
                                item = item,
                                current = current,
                                dragging = isDragging,
                                onClick = { vm.skipTo(index) },
                                onMore = {
                                    onMore(
                                        item.songId,
                                        if (current) null else ({
                                            val at = latestIndex
                                            val removed = vm.removeItem(at)
                                            if (removed != null) showUndo("„${item.title}“ entfernt") { vm.reinsertItem(at, removed) }
                                        }),
                                    )
                                },
                                handle = {
                                    IconButton(onClick = {}, modifier = Modifier.draggableHandle()) {
                                        Icon(Icons.Filled.DragHandle, contentDescription = "Verschieben")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQueues) QueuesDialog(vm, onDismiss = { showQueues = false })
}

@Composable
private fun QueueRow(
    index: Int,
    item: QueueItemUi,
    current: Boolean,
    dragging: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
    handle: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (dragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current) {
            Icon(Icons.Filled.PlayArrow, contentDescription = "Spielt", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
        } else {
            Text("${index + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            item.artist?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        io.github.mario2712.dropcrate.ui.library.FavoriteMark(item.songId)
        Spacer(Modifier.width(8.dp))
        Text(formatDuration(item.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = onMore) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Song-Menü", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        handle()
    }
}
