package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Kopfzeile der Mehrfachauswahl: Anzahl, Alle auswählen, Beenden. */
@Composable
fun SelectionTopBar(count: Int, onSelectAll: () -> Unit, onClear: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, contentDescription = "Auswahl beenden") }
            Text(if (count == 1) "1 ausgewählt" else "$count ausgewählt", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, contentDescription = "Alle auswählen") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
    }
}

/** Aktionen für die markierten Songs (ersetzt während der Auswahl den Mini-Player). */
@Composable
fun SelectionActionBar(
    vm: LibraryViewModel,
    songIds: List<String>,
    onEditTags: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onFavorite: (Boolean) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val transferMenu = rememberTransferMenu(vm, songIds)
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BarAction(Icons.Filled.Edit, "Tags", Modifier.weight(1f), onEditTags)
            BarAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Als nächstes", Modifier.weight(1f), onPlayNext)
            BarAction(Icons.AutoMirrored.Filled.QueueMusic, "Anhängen", Modifier.weight(1f), onAddToQueue)
            BarAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Playlist", Modifier.weight(1f), onAddToPlaylist)
            BarAction(Icons.Filled.Favorite, "Favorit", Modifier.weight(1f)) { onFavorite(true) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                BarAction(Icons.Filled.MoreVert, "Mehr", Modifier) { menuOpen = true }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Aus Favoriten entfernen") }, onClick = { menuOpen = false; onFavorite(false) })
                    transferMenu.forEach { (label, action) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; action() })
                    }
                }
            }
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) { Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary) }
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1)
        Spacer(Modifier.height(2.dp))
    }
}

/** Aktionen für eine Auswahl von Interpreten, Genres, Sammlungen, Alben oder Ordnern (alle zugehörigen Songs). */
@Composable
fun GroupActionBar(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditTags: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BarAction(Icons.Filled.PlayArrow, "Abspielen", Modifier.weight(1f), onPlay)
            BarAction(Icons.Filled.Shuffle, "Zufällig", Modifier.weight(1f), onShuffle)
            BarAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Als nächstes", Modifier.weight(1f), onPlayNext)
            BarAction(Icons.AutoMirrored.Filled.QueueMusic, "Anhängen", Modifier.weight(1f), onAddToQueue)
            BarAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Playlist", Modifier.weight(1f), onAddToPlaylist)
            BarAction(Icons.Filled.Edit, "Tags", Modifier.weight(1f), onEditTags)
        }
    }
}
