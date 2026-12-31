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
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import io.github.mario2712.dropcrate.data.db.TransferType
import kotlinx.coroutines.launch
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
    var confirmRemoveLocal by remember(songId) { mutableStateOf(false) }
    val transferScope = androidx.compose.runtime.rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    fun run(block: () -> Unit) { onDismiss(); block() }
    fun transfer(type: TransferType) {
        transferScope.launch {
            val n = vm.enqueueTransfer(type, listOf(songId))
            android.widget.Toast.makeText(context, transferToast(type, n), android.widget.Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }

    if (confirmRemoveLocal) {
        RemoveLocalDialog(count = 1, onConfirm = { confirmRemoveLocal = false; transfer(TransferType.REMOVE_LOCAL) }, onDismiss = { confirmRemoveLocal = false })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        val d = details
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            // Kopf
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CoverImage(vm.coverFile(d?.coverKey), size = 56.dp, fallback = Icons.Filled.MusicNote)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        FolderTree.displayTitle(d?.title, d?.relativePath) ?: "",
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
            // Speicherort (LIB-08/11/12) – nie wird ein Song vollständig gelöscht (LIB-13)
            if (d != null && d.hasDropbox && !d.hasLocal) {
                SheetItem(Icons.Filled.Download, "Aufs Handy laden", "Datei in den lokalen Musikordner kopieren") { transfer(TransferType.DOWNLOAD) }
            }
            if (d != null && d.hasDropbox && d.hasLocal) {
                SheetItem(Icons.Filled.CloudQueue, "Nur in Dropbox behalten", "Lokale Kopie entfernen (nach Prüfsummen-Vergleich)") { confirmRemoveLocal = true }
            }
            if (d != null && d.hasLocal && !d.hasDropbox) {
                SheetItem(Icons.Filled.CloudUpload, "In Dropbox hochladen", "Gleicher Pfad im Dropbox-Musikordner") { transfer(TransferType.UPLOAD) }
            }
            extras.forEach { e -> SheetItem(e.icon, e.label, null) { run(e.onClick) } }
            // Details
            SheetItem(Icons.Filled.Info, "Details", null, trailing = if (showDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore) {
                showDetails = !showDetails
            }
            AnimatedVisibility(showDetails && d != null) { d?.let { DetailsBlock(it) { id, title -> run { actions.goToAlbum(id, title) } } } }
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
private fun DetailsBlock(d: SongDetails, onOpenAlbum: (Long, String) -> Unit) {
    val vm = LocalLibraryVm.current
    val files = if (vm != null) remember(d.songId) { vm.filesOfSong(d.songId) }.collectAsStateWithLifecycle(emptyList()).value else emptyList()
    Column(Modifier.fillMaxWidth().padding(start = 64.dp, end = 20.dp, bottom = 8.dp)) {
        SongInfoContent(d, files = files, onOpenAlbum = onOpenAlbum)
        if (vm != null && files.size > 1) {
            TextButton(onClick = { vm.reidentifySong(d.songId) }) { Text("Dateien neu einlesen und zuordnen") }
        }
    }
}

/** Ausführliche Song-Infos (Tags, Datei, Nutzung) – im Aktionsblatt und im Info-Dialog des Titelbildschirms. */
@Composable
fun SongInfoContent(
    d: SongDetails,
    extra: List<Pair<String, String?>> = emptyList(),
    files: List<io.github.mario2712.dropcrate.data.db.SongFileEntity> = emptyList(),
    /** Antippen eines „Auch auf“-Albums öffnet es (null = nur Anzeige). */
    onOpenAlbum: ((albumId: Long, title: String) -> Unit)? = null,
) {
    val libVm = LocalLibraryVm.current
    val alsoOn = if (libVm != null) remember(d.songId) { libVm.alsoOnOfSong(d.songId) }.collectAsStateWithLifecycle(emptyList()).value else emptyList()
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM)
    val dateTime = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    fun numbered(n: Int?, total: Int?) = n?.let { if (total != null && total > 0) "$it / $total" else it.toString() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InfoHeading("Tags")
        DetailLine("Titel", d.title)
        DetailLine("Interpret", d.artistDisplay)
        DetailLine("Album", d.albumTitle)
        // Weitere Alben („Auch auf Album“), z. B. derselbe Song auf einem Soundtrack und dem Studioalbum
        alsoOn.forEachIndexed { i, a ->
            val pos = listOfNotNull(a.discNo?.let { "CD $it" }, a.trackNo?.let { "Nr. $it" }).joinToString(" · ")
            val text = a.title + if (pos.isNotEmpty()) " · $pos" else ""
            Row(if (onOpenAlbum != null) Modifier.clickable { onOpenAlbum(a.albumId, a.title) } else Modifier) {
                Text(if (i == 0) "Auch auf" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
                Text(text, style = MaterialTheme.typography.bodySmall, color = if (onOpenAlbum != null) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified)
            }
        }
        DetailLine("Album-Künstler", io.github.mario2712.dropcrate.data.tags.MultiValueSplitter.displayNames(d.albumArtist)?.takeIf { it != d.artistDisplay })
        DetailLine("Komponist", d.composers)
        DetailLine("Songtexter", d.lyricists)
        DetailLine("Genre", d.genres)
        DetailLine("Sammlung", d.collections)
        DetailLine("Jahr", d.year?.toString())
        DetailLine("Titel-Nr.", numbered(d.trackNo, d.trackTotal))
        DetailLine("CD-Nr.", numbered(d.discNo, d.discTotal))
        DetailLine("Songtext", if (d.hasLyrics) "eingebettet" else "keiner")
        InfoHeading("Datei")
        DetailLine(
            "Speicherort",
            when {
                d.hasLocal && d.hasDropbox -> "Handy und Dropbox"
                d.hasLocal -> "nur Handy"
                d.hasDropbox -> "nur Dropbox" + if (d.cached) " (offline verfügbar)" else ""
                else -> "nicht vorhanden"
            },
        )
        if (files.size > 1 || files.any { it.relativePath != d.relativePath }) {
            // Alle zugeordneten Dateien (hilft, falsch zugeordnete Dateien zu erkennen)
            files.forEach { f ->
                DetailLine(
                    if (f.source == io.github.mario2712.dropcrate.data.db.FileSource.LOCAL) "Datei (Handy)" else "Datei (Dropbox)",
                    f.relativePath + if (f.status == io.github.mario2712.dropcrate.data.db.FileStatus.MISSING) " (nicht vorhanden)" else "",
                )
            }
        } else {
            DetailLine("Pfad", d.relativePath?.let { it + if (d.fileStatus == "MISSING") " (nicht vorhanden)" else "" })
            DetailLine("Dropbox-Pfad", d.dropboxPath?.takeIf { it != d.relativePath })
        }
        DetailLine("Format", listOfNotNull("MP3", d.bitrate?.let { "$it kbit/s" }, d.sampleRate?.let { formatSampleRate(it) }).joinToString(" · "))
        DetailLine("Größe", d.size?.let { formatSize(it) })
        DetailLine("Dauer", formatDuration(d.durationMs))
        InfoHeading("Nutzung")
        extra.forEach { (k, v) -> DetailLine(k, v) }
        DetailLine("Favorit", if (d.favorite) d.favoritedAt?.let { "seit " + date.format(Date(it)) } ?: "ja" else "nein")
        DetailLine("Gespielt", "${d.playCount}×" + (d.lastPlayed?.let { " · zuletzt ${dateTime.format(Date(it))}" } ?: ""))
        DetailLine("Übersprungen", "${d.skipCount}×")
        DetailLine("Hinzugefügt", date.format(Date(d.dateAdded)))
    }
}

@Composable
private fun InfoHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun DetailLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

fun formatSize(bytes: Long): String = String.format(Locale.GERMANY, "%.1f MB", bytes / 1_048_576.0)
fun formatSampleRate(hz: Int): String = String.format(Locale.GERMANY, "%.1f kHz", hz / 1000.0)

/** Bestätigung für „Nur in Dropbox behalten“. */
@Composable
fun RemoveLocalDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nur in Dropbox behalten?") },
        text = {
            Text(
                (if (count == 1) "Die lokale Datei wird" else "$count lokale Dateien werden") +
                    " vom Handy entfernt – aber nur, wenn die Dropbox-Kopie nachweislich identisch ist (Prüfsumme). " +
                    "Der Titel bleibt in der Bibliothek und ist weiterhin über die Dropbox abspielbar.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Entfernen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

fun transferToast(type: TransferType, count: Int): String = when {
    count == 0 -> "Bereits in Arbeit oder nichts zu tun"
    type == TransferType.DOWNLOAD -> "$count Titel werden aufs Handy geladen"
    type == TransferType.UPLOAD -> "$count Titel werden in die Dropbox hochgeladen"
    else -> "$count lokale Kopien werden geprüft und entfernt"
}

/**
 * Sammel-Aktionen für Ordner/Album (LIB-08/11/12): liefert Menüeinträge und zeigt bei Bedarf die Bestätigung an.
 * Es werden jeweils nur die Titel berücksichtigt, für die die Aktion sinnvoll ist.
 */
@Composable
fun rememberTransferMenu(vm: LibraryViewModel, songIds: List<String>): List<Pair<String, () -> Unit>> {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingRemove by remember { mutableStateOf<List<String>?>(null) }
    fun start(type: TransferType) {
        scope.launch {
            val candidates = vm.transferCandidates(type, songIds)
            if (type == TransferType.REMOVE_LOCAL && candidates.isNotEmpty()) {
                pendingRemove = candidates
            } else {
                val n = vm.enqueueTransfer(type, candidates)
                android.widget.Toast.makeText(context, transferToast(type, n), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    pendingRemove?.let { ids ->
        RemoveLocalDialog(
            count = ids.size,
            onConfirm = {
                pendingRemove = null
                scope.launch {
                    val n = vm.enqueueTransfer(TransferType.REMOVE_LOCAL, ids)
                    android.widget.Toast.makeText(context, transferToast(TransferType.REMOVE_LOCAL, n), android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { pendingRemove = null },
        )
    }
    return listOf(
        "Alle aufs Handy laden" to { start(TransferType.DOWNLOAD) },
        "Alle nur in Dropbox behalten …" to { start(TransferType.REMOVE_LOCAL) },
        "Lokale Titel in Dropbox hochladen" to { start(TransferType.UPLOAD) },
    )
}

/** Zugriff auf das Bibliotheks-ViewModel für Details (Dateiliste, Neu-Einlesen) im Aktionsblatt. */
val LocalLibraryVm = androidx.compose.runtime.staticCompositionLocalOf<LibraryViewModel?> { null }
