package io.github.mario2712.dropcrate.ui.tagedit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import io.github.mario2712.dropcrate.data.lookup.CoverCandidate
import io.github.mario2712.dropcrate.data.lookup.LyricsCandidate
import io.github.mario2712.dropcrate.ui.library.formatDuration

/** Ergebnisse der integrierten Cover-Suche (ART-02) mit Freitext-Suche und Browser-Ausweichweg. */
@Composable
fun CoverResultsDialog(
    results: List<CoverCandidate>,
    searching: Boolean,
    initialQuery: String,
    onSearch: (String) -> Unit,
    onPick: (CoverCandidate) -> Unit,
    onBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cover suchen") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.replace('\n', ' ') },
                    label = { Text("Suchbegriff") },
                    // Mehrzeilig, damit lange Albumtitel vollständig sichtbar sind
                    singleLine = false,
                    maxLines = 4,
                    trailingIcon = { IconButton(onClick = { onSearch(query) }) { Icon(Icons.Filled.Search, contentDescription = "Suchen") } },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch(query) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                if (!searching && results.isEmpty()) {
                    Text("Nichts gefunden. Suchbegriff anpassen oder im Browser suchen.", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 8.dp))
                }
                LazyVerticalGrid(GridCells.Adaptive(110.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                    items(results, key = { it.fullUrl }) { c ->
                        Column(Modifier.padding(4.dp).clickable(enabled = !searching) { onPick(c) }) {
                            SubcomposeAsyncImage(
                                model = c.thumbnailUrl,
                                contentDescription = c.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                error = { Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) { Text("kein Bild", style = MaterialTheme.typography.labelSmall) } },
                            )
                            Text(c.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(c.artist, c.year).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text("${c.source} · ${c.sizeLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        dismissButton = { TextButton(onClick = onBrowser) { Text("Im Browser suchen") } },
    )
}

/** Ergebnisse der Songtext-Suche über LRCLIB (LYR-05) mit Vorschau. */
@Composable
fun LyricsResultsDialog(
    results: List<LyricsCandidate>,
    searching: Boolean,
    onPick: (String) -> Unit,
    onBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    var preview by rememberSaveable { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Songtext suchen (LRCLIB)") },
        text = {
            Column {
                if (searching) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!searching && results.isEmpty()) Text("Nichts gefunden. Versuche die Suche im Browser.")
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    items(results, key = { it.id }) { c ->
                        val text = c.plainText()
                        Column(Modifier.fillMaxWidth().clickable { preview = if (preview == c.id) null else c.id }.padding(vertical = 8.dp)) {
                            Text(c.track, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(c.artist, c.album, c.durationSec?.let { formatDuration((it * 1000).toLong()) }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (text != null) {
                                Text(
                                    if (preview == c.id) text else text.lines().take(2).joinToString(" / "),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = if (preview == c.id) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { onPick(text) }) { Text("Übernehmen") }
                                }
                            } else {
                                Text("(instrumental / kein Text)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        dismissButton = { TextButton(onClick = onBrowser) { Text("Im Browser suchen") } },
    )
}
