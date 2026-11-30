package io.github.mario2712.dropcrate.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mario2712.dropcrate.data.db.OutboxCounts
import io.github.mario2712.dropcrate.data.db.OutboxRow
import io.github.mario2712.dropcrate.data.db.OutboxState
import io.github.mario2712.dropcrate.data.library.FolderTree

fun outboxSummary(c: OutboxCounts, canUpload: Boolean): String {
    if (c.pending + c.conflicts + c.failed == 0) return "Alles hochgeladen"
    return listOfNotNull(
        c.pending.takeIf { it > 0 }?.let { "$it warten auf Upload" + if (!canUpload) " (Netz erlaubt gerade keine Uploads)" else "" },
        c.conflicts.takeIf { it > 0 }?.let { if (it == 1) "1 Konflikt" else "$it Konflikte" },
        c.failed.takeIf { it > 0 }?.let { "$it fehlgeschlagen" },
    ).joinToString(" · ")
}

/** Liste der Tag-Änderungen im Ausgang; Konflikte und Fehler lassen sich hier auflösen (EDT-07). */
@Composable
fun OutboxDialog(rows: List<OutboxRow>, onResolve: (String, Boolean) -> Unit, onRetry: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tag-Änderungen") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(rows, key = { it.songId }) { r ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(FolderTree.displayTitle(r.title, r.relativePath) ?: "", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            when (r.state) {
                                OutboxState.PENDING -> "Wartet auf Upload"
                                OutboxState.CONFLICT -> "Konflikt: Die Dropbox-Datei wurde inzwischen anderswo verändert."
                                OutboxState.FAILED -> "Fehler: ${r.error ?: "unbekannt"}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (r.state == OutboxState.PENDING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                        when (r.state) {
                            OutboxState.CONFLICT -> Row {
                                TextButton(onClick = { onResolve(r.songId, true) }) { Text("Meine übernehmen") }
                                TextButton(onClick = { onResolve(r.songId, false) }) { Text("Dropbox behalten") }
                            }
                            OutboxState.FAILED -> Row {
                                TextButton(onClick = { onRetry(r.songId) }) { Text("Erneut") }
                                TextButton(onClick = { onResolve(r.songId, false) }) { Text("Verwerfen") }
                            }
                            OutboxState.PENDING -> Unit
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
