package io.github.mario2712.dropcrate.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.SongDetails
import io.github.mario2712.dropcrate.data.library.FolderTree
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Aktionen, die das Aktionsblatt auslösen kann (vom Hauptgerüst bereitgestellt). */
class SongSheetActions(
    val playNext: (songId: String, label: String) -> Unit,
    val addToQueue: (songId: String, label: String) -> Unit,
    val addToPlaylist: (songId: String) -> Unit,
    val showLyrics: (songId: String, title: String?) -> Unit,
    val toggleFavorite: (songId: String) -> Unit,
    val goToAlbum: (albumId: Long, title: String) -> Unit,
    val goToArtist: (personId: Long, name: String) -> Unit,
    val goToFolder: (path: String) -> Unit,
    val editTags: (songId: String) -> Unit,
)

/**
 * Aktionsblatt eines Songs (Long-Press bzw. „⋯“ im Titelbildschirm): Kopf mit Cover und Favorit,
 * Schnellaktionen, Navigation, Bearbeiten und aufklappbare Details. Bewusst ohne Funktionen,
 * die Dropcrate nicht hat (z. B. Löschen, laut Spezifikation LIB-13 ausgeschlossen).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionSheet(
    vm: LibraryViewModel,
    songId: String,
    extras: List<SheetAction>,
    actions: SongSheetActions,
    onDismiss: () -> Unit,
) {
    val details by remember(songId) { vm.songDetails(songId) }.collectAsStateWithLifecycle(null)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDetails by rememberSaveable(songId) { mutableStateOf(false) }
    fun run(block: () -> Unit) { onDismiss(); block() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        val d = details
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            // Kopf
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(vm.coverFile(d?.coverKey), size = 56.dp, fallback = Icons.Filled.MusicNote)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        d?.title ?: d?.relativePath?.let(FolderTree::fileName) ?: "",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val sub = listOfNotNull(d?.artistDisplay, d?.albumTitle).joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { actions.toggleFavorite(songId) }) {
                    val fav = d?.favorite == true
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (fav) "Aus Favoriten entfernen" else "Zu Favoriten",
                        tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            val label = d?.title ?: "Titel"
            // Schnellaktionen
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Als nächstes", Modifier.weight(1f)) { run { actions.playNext(songId, label) } }
                QuickAction(Icons.AutoMirrored.Filled.QueueMusic, "Anhängen", Modifier.weight(1f)) { run { actions.addToQueue(songId, label) } }
                QuickAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Playlist", Modifier.weight(1f)) { run { actions.addToPlaylist(songId) } }
                QuickAction(Icons.Filled.Lyrics, "Songtext", Modifier.weight(1f)) { run { actions.showLyrics(songId, d?.title) } }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            // Navigation
            d?.albumId?.let { id -> SheetItem(Icons.Filled.Album, "Zum Album", d.albumTitle) { run { actions.goToAlbum(id, d.albumTitle ?: "Album") } } }
            if (d?.artistId != null && d.artistName != null) {
                SheetItem(Icons.Filled.Person, "Zum Interpreten", d.artistName) { run { actions.goToArtist(d.artistId, d.artistName) } }
            }
            d?.relativePath?.let { path ->
                val folder = FolderTree.parent(path)
                SheetItem(Icons.Filled.Folder, "Ordner öffnen", folder.ifEmpty { "Musik" }) { run { actions.goToFolder(folder) } }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            // Bearbeiten & Kontext
            SheetItem(Icons.Filled.Edit, "Tags bearbeiten", null) { run { actions.editTags(songId) } }
            extras.forEach { e -> SheetItem(e.icon, e.label, null) { run(e.onClick) } }
            // Details
            SheetItem(Icons.Filled.Info, "Details", null, trailing = if (showDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore) {
                showDetails = !showDetails
            }
            AnimatedVisibility(showDetails && d != null) { d?.let { DetailsBlock(it) } }
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.background, modifier = modifier) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun SheetItem(icon: ImageVector, label: String, detail: String?, trailing: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (!detail.isNullOrBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) Icon(trailing, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DetailsBlock(d: SongDetails) {
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM)
    Column(Modifier.fillMaxWidth().padding(start = 64.dp, end = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DetailLine("Datei", d.relativePath + if (d.fileStatus == "MISSING") " (nicht vorhanden)" else "")
        DetailLine("Format", listOfNotNull("MP3", d.bitrate?.let { "$it kbit/s" }, d.sampleRate?.let { formatSampleRate(it) }).joinToString(" · "))
        DetailLine("Größe", d.size?.let { formatSize(it) })
        DetailLine("Dauer", formatDuration(d.durationMs))
        DetailLine("Jahr", d.year?.toString())
        DetailLine("Gespielt", "${d.playCount}×" + (d.lastPlayed?.let { " · zuletzt ${date.format(Date(it))}" } ?: ""))
        DetailLine("Übersprungen", "${d.skipCount}×")
        DetailLine("Hinzugefügt", date.format(Date(d.dateAdded)))
    }
}

@Composable
private fun DetailLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

fun formatSize(bytes: Long): String = String.format(Locale.GERMANY, "%.1f MB", bytes / 1_048_576.0)
fun formatSampleRate(hz: Int): String = String.format(Locale.GERMANY, "%.1f kHz", hz / 1000.0)
