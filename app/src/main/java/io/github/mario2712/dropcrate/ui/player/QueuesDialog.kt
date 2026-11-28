package io.github.mario2712.dropcrate.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.QueueEntity
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Warteschlangen-Dialog wie in Musicolet (QUE-08). */
@Composable
fun QueuesDialog(vm: PlayerViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val queues by vm.queueList.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<QueueEntity?>(null) }

    val local = remember(queues) { queues.toMutableStateList() }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        local.add(to.index, local.removeAt(from.index))
        vm.reorderQueues(local.map { it.queueId })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
        title = { Text("Warteschlangen") },
        text = {
            Column {
                if (local.isEmpty()) Text("Keine Warteschlangen.")
                LazyColumn(Modifier.heightIn(max = 420.dp), state = listState) {
                    itemsIndexed(local, key = { _, q -> q.queueId }) { index, q ->
                        ReorderableItem(reorderState, key = q.queueId) { _ ->
                            val active = q.queueId == state.queueId
                            Row(
                                Modifier.fillMaxWidth().clickable { if (!active) vm.switchQueue(q.queueId) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = {}, modifier = Modifier.draggableHandle().size(36.dp)) {
                                    Icon(Icons.Filled.DragHandle, contentDescription = "Verschieben")
                                }
                                RadioButton(selected = active, onClick = { if (!active) vm.switchQueue(q.queueId) })
                                Text("${index + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(6.dp))
                                if (active && state.isPlaying) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Spielt", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                                Text(q.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                                IconButton(onClick = { renaming = q }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Umbenennen")
                                }
                                IconButton(onClick = { vm.deleteQueue(q.queueId) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = "Löschen")
                                }
                            }
                        }
                    }
                }
                if (local.size > 1) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                    TextButton(onClick = vm::deleteOtherQueues) { Text("ALLE ANDEREN WARTESCHLANGEN LÖSCHEN") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )

    renaming?.let { q ->
        var name by rememberSaveable(q.queueId) { mutableStateOf(q.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Warteschlange umbenennen") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.replace('\n', ' ') }, singleLine = false, maxLines = 3) },
            confirmButton = { TextButton(onClick = { vm.renameQueue(q.queueId, name); renaming = null }) { Text("Speichern") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Abbrechen") } },
        )
    }
}
