package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.mario2712.dropcrate.data.network.NetPermissions
import io.github.mario2712.dropcrate.data.network.NetworkClass
import io.github.mario2712.dropcrate.data.network.NetworkPolicy
import io.github.mario2712.dropcrate.data.network.SourceMode
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.mario2712.dropcrate.data.library.FolderTree
import java.io.File

/** Aktuelle Abspielbarkeit (Netzwerk-Regeln, Quellenmodus) für Song-Zeilen (SRC-04/05). */
data class Availability(val permissions: NetPermissions, val hideUnavailable: Boolean)

val LocalAvailability = staticCompositionLocalOf {
    Availability(NetPermissions.evaluate(NetworkClass.WIFI, NetworkPolicy.DEFAULT, SourceMode.LOCAL_AND_DROPBOX, false), false)
}

fun unavailableReason(p: NetPermissions): String = when {
    p.sourceMode == SourceMode.LOCAL_ONLY -> "Quellenmodus „Nur lokal“ – Dropbox-Titel sind aus"
    p.sourceMode == SourceMode.LOCAL_AND_CACHE -> "Nicht offline verfügbar (Quellenmodus „Lokal + Offline-Cache“)"
    p.network == NetworkClass.OFFLINE -> "Offline – dieser Titel liegt nur in der Dropbox"
    p.streamNeedsConfirmation -> "Hotspot: Streamen erst nach Bestätigung – starte die Wiedergabe über eine Liste"
    else -> "Streamen ist im Netz „${p.network.label}“ nicht erlaubt"
}

/** Formatiert Millisekunden als m:ss bzw. h:mm:ss. */
fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun CoverImage(file: File?, modifier: Modifier = Modifier, size: Dp? = null, fallback: ImageVector = Icons.Filled.Album) {
    val m = (if (size != null) modifier.size(size) else modifier)
        .clip(RoundedCornerShape(6.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
    if (file != null) {
        AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = m)
    } else {
        Box(m, contentAlignment = Alignment.Center) {
            Icon(fallback, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Song-Zeile. Fehlt der Titel, wird der Dateiname grau/kursiv als Platzhalter gezeigt (TAG-05). */
/** Song-IDs der Favoriten für das kleine Herz in Listen (leer = keine Markierung). */
val LocalFavoriteIds = androidx.compose.runtime.staticCompositionLocalOf<Set<String>> { emptySet() }

/** Kleines Herz vor der Dauer, nur bei Favoriten. */
@Composable
fun FavoriteMark(songId: String?) {
    if (songId == null || songId !in LocalFavoriteIds.current) return
    Spacer(Modifier.width(8.dp))
    Icon(
        Icons.Filled.Favorite,
        contentDescription = "Favorit",
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(14.dp),
    )
}

@Composable
fun SongItem(
    title: String?,
    relativePath: String?,
    subtitle: String?,
    durationMs: Long,
    leading: String? = null,
    cover: File? = null,
    showCover: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Nur in der Dropbox vorhanden → Wolken-Symbol (LIB-07). */
    remote: Boolean = false,
    /** Dropbox-Datei vollständig im Cache (offline abspielbar). */
    cached: Boolean = false,
    /**
     * Mit Song-ID: lang drücken startet die Mehrfachauswahl, Antippen markiert dann; das Song-Menü ([onLongClick])
     * öffnet sich über „⋯“ am Zeilenende.
     */
    songId: String? = null,
    onClick: () -> Unit,
) {
    val availability = LocalAvailability.current
    val unavailable = remote && !availability.permissions.canPlay(hasLocal = false, hasDropbox = true, cached = cached)
    if (unavailable && availability.hideUnavailable) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val selection = LocalSongSelection.current
    val selecting = songId != null && selection.active
    val selected = songId != null && selection.isSelected(songId)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(
                onClick = {
                    when {
                        selecting -> selection.toggle(songId!!)
                        unavailable -> android.widget.Toast.makeText(context, unavailableReason(availability.permissions), android.widget.Toast.LENGTH_SHORT).show()
                        else -> onClick()
                    }
                },
                onLongClick = if (songId != null) ({ selection.toggle(songId) }) else onLongClick,
            )
            .padding(start = 16.dp, end = if (songId != null && onLongClick != null) 4.dp else 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (selected) "Ausgewählt" else "Nicht ausgewählt",
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp).size(24.dp),
            )
        }
        Row(Modifier.weight(1f).alpha(if (unavailable) 0.38f else 1f), verticalAlignment = Alignment.CenterVertically) {
        if (showCover) {
            CoverImage(cover, size = 44.dp, fallback = Icons.Filled.MusicNote)
            Spacer(Modifier.width(12.dp))
        } else if (leading != null) {
            Text(
                leading,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(
                    relativePath?.let(FolderTree::titleFromFile) ?: "Unbekannt",
                    style = MaterialTheme.typography.bodyLarge,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (remote) {
            Spacer(Modifier.width(8.dp))
            Icon(
                if (cached) Icons.Filled.CloudDone else Icons.Filled.Cloud,
                contentDescription = if (cached) "Nur in der Dropbox, offline verfügbar" else "Nur in der Dropbox",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        FavoriteMark(songId)
        if (durationMs > 0) {
            Spacer(Modifier.width(8.dp))
            Text(formatDuration(durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        }
        if (songId != null && onLongClick != null) {
            if (selecting) {
                Spacer(Modifier.width(12.dp))
            } else {
                IconButton(onClick = onLongClick, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Song-Menü", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Meldet die Song-IDs der sichtbaren Liste an die Mehrfachauswahl (für „Alle auswählen“ und die Reihenfolge). */
@Composable
fun RegisterSelectable(ids: List<String>) {
    val selection = LocalSongSelection.current
    androidx.compose.runtime.SideEffect { selection.visibleIds = ids }
}

/** Einfache Listenzeile mit Name und Anzahl (Interpreten, Genres, Sammlungen, Ordner). */
@Composable
fun NamedItem(name: String, detail: String?, icon: ImageVector? = null, selectKey: String? = null, onClick: () -> Unit) {
    // Mit [selectKey]: lang drücken startet die Mehrfachauswahl (Kombinationen abspielen)
    val selection = LocalGroupSelection.current
    val selecting = selectKey != null && selection.active
    val selected = selectKey != null && selection.isSelected(selectKey)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) selection.toggle(selectKey!!) else onClick() },
                onLongClick = selectKey?.let { k -> { selection.toggle(k) } },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (selected) "Ausgewählt" else "Nicht ausgewählt",
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp).size(24.dp),
            )
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(16.dp))
        }
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AlbumTile(title: String, subtitle: String, cover: File?, placeholder: String? = null, selectKey: String? = null, onClick: () -> Unit) {
    val selection = LocalGroupSelection.current
    val selecting = selectKey != null && selection.active
    val selected = selectKey != null && selection.isSelected(selectKey)
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) selection.toggle(selectKey!!) else onClick() },
                onLongClick = selectKey?.let { k -> { selection.toggle(k) } },
            )
            .padding(8.dp),
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = if (selected) "Ausgewählt" else "Nicht ausgewählt",
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp).size(22.dp),
            )
        }
        if (cover == null && placeholder != null) {
            // Ohne Cover: Text (z. B. Jahreszahl) statt des Noten-Symbols
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                // Jahresspanne „2010–2015“ untereinander, damit nichts umbricht
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                    val parts = placeholder.split('–').map { it.trim() }.filter { it.isNotEmpty() }
                    parts.forEachIndexed { i, part ->
                        if (i > 0) {
                            Text("–", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            part,
                            style = if (parts.size > 1) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            CoverImage(cover, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Filter-Suchfeld mit optionalem Sortiermenü (NAV-02b). */
@Composable
fun <T> FilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    sortOptions: List<Pair<T, String>> = emptyList(),
    selectedSort: T? = null,
    onSortChange: (T) -> Unit = {},
    /** Zeigt ein Mischen-Symbol: alle vorhandenen Songs zufällig abspielen. */
    onShuffleAll: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        TextField(
            value = query,
            // Mehrzeilig, damit lange Suchbegriffe vollständig sichtbar sind; Zeilenumbrüche werden nicht übernommen.
            onValueChange = { onQueryChange(it.replace('\n', ' ')) },
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Filled.Clear, contentDescription = "Filter löschen") }
                }
            },
            singleLine = false,
            maxLines = 3,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.weight(1f),
        )
        if (onShuffleAll != null) {
            IconButton(onClick = onShuffleAll) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Alle Titel zufällig abspielen")
            }
        }
        if (sortOptions.isNotEmpty()) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sortieren")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    sortOptions.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    label,
                                    color = if (value == selectedSort) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            onClick = { onSortChange(value); menuOpen = false },
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
}

/** Umschalt-Chips wie in Musicolet ("Interpreten | Album-Künstler | Komponisten"). */
@Composable
fun <T> ChipRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color.Transparent,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = value == selected,
                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                    borderColor = MaterialTheme.colorScheme.outline,
                ),
            )
        }
    }
}

/** Kopfzeile von Detail-Screens mit Zurück-Pfeil. */
@Composable
fun DetailHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    menu: List<Pair<String, () -> Unit>> = emptyList(),
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = 4.dp, top = 4.dp, bottom = 4.dp)) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück") }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        if (menu.isNotEmpty()) {
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Optionen") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    menu.forEach { (label, action) -> DropdownMenuItem(text = { Text(label) }, onClick = { menuOpen = false; action() }) }
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Filtert Elemente nach einem Suchtext (Groß-/Kleinschreibung egal). */
fun <T> List<T>.filterBy(query: String, text: (T) -> String?): List<T> {
    val q = query.trim()
    if (q.isEmpty()) return this
    return filter { text(it)?.contains(q, ignoreCase = true) == true }
}

fun songCountLabel(n: Int) = if (n == 1) "1 Titel" else "$n Titel"

/** Gesamtdauer für Kopfzeilen: „35:55“, „1:05:28“, ab 24 Stunden „1 Tag 4:12:33“ bzw. „3 Tage 4:12:33“. */
fun formatTotalDuration(ms: Long): String {
    val total = ms / 1000
    val days = total / 86_400
    if (days == 0L) return formatDuration(ms)
    val rest = total % 86_400
    val time = "%d:%02d:%02d".format(rest / 3600, (rest % 3600) / 60, rest % 60)
    return (if (days == 1L) "1 Tag " else "$days Tage ") + time
}

/** „40 Titel · 2 h 35 min“ (ohne Dauer, wenn unbekannt). */
fun songSummary(n: Int, totalMs: Long): String =
    if (totalMs > 0) "${songCountLabel(n)} · ${formatTotalDuration(totalMs)}" else songCountLabel(n)

/** Knöpfe „Alle abspielen“ und „Zufällig“ über einer Song-Liste. */
@Composable
fun PlayAllBar(count: Int, onPlay: () -> Unit, onShuffle: () -> Unit) {
    if (count == 0) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        androidx.compose.material3.FilledTonalButton(onClick = onPlay, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Alle abspielen", maxLines = 1)
        }
        androidx.compose.material3.OutlinedButton(onClick = onShuffle, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Zufällig", maxLines = 1)
        }
    }
}

/** Meldet die Einträge einer Interpreten-/Genre-/Alben-/Ordnerliste an die Mehrfachauswahl (Schlüssel → Name). */
@Composable
fun RegisterSelectableGroups(entries: List<Pair<String, String>>) {
    val selection = LocalGroupSelection.current
    androidx.compose.runtime.SideEffect {
        selection.visibleIds = entries.map { it.first }
        selection.labels = entries.toMap()
    }
}
