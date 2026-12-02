package io.github.mario2712.dropcrate.ui.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mario2712.dropcrate.data.db.RepeatMode
import io.github.mario2712.dropcrate.ui.library.EmptyHint
import io.github.mario2712.dropcrate.ui.library.formatDuration

/** Titelbildschirm des aktuellen Songs (Spezifikation 2.6). */
@Composable
fun NowPlayingScreen(
    vm: PlayerViewModel,
    onAddToPlaylist: (songId: String) -> Unit,
    onMore: (songId: String) -> Unit,
    onShuffleAll: () -> Unit = {},
    onOpenQueue: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val userState by vm.currentUserState.collectAsStateWithLifecycle()
    var showLyrics by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    if (!state.hasMedia) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.MusicOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
            EmptyHint("Nichts in der Wiedergabe. Tippe in der Bibliothek auf einen Titel.")
            androidx.compose.material3.FilledTonalButton(onClick = onShuffleAll) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                Text("Alle Titel zufällig")
            }
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Cover; Wischen = nächster/vorheriger Titel (NOW-04)
        var dragX by remember { mutableStateOf(0f) }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragX = 0f },
                        onDragEnd = {
                            if (dragX < -120) vm.next() else if (dragX > 120) vm.previous()
                        },
                        onHorizontalDrag = { _, amount -> dragX += amount },
                    )
                },
        ) {
            Artwork(state, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(24.dp))
        Text(state.title ?: "", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        state.artist?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        state.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        Spacer(Modifier.height(16.dp))

        // Aktionsreihe
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val fav = userState?.favorite == true
            IconButton(onClick = vm::toggleFavorite) {
                Icon(
                    if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (fav) "Aus Favoriten entfernen" else "Zu Favoriten",
                    tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = { showInfo = true }) { Icon(Icons.Filled.Info, contentDescription = "Info") }
            IconButton(onClick = { state.songId?.let(onAddToPlaylist) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Zu Playlist hinzufügen") }
            IconButton(onClick = { state.songId?.let(onMore) }) { Icon(Icons.Filled.MoreHoriz, contentDescription = "Mehr") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = vm::cycleRepeat) {
                Icon(
                    if (state.repeat == RepeatMode.SONG) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = when (state.repeat) {
                        RepeatMode.OFF -> "Wiederholen: aus"
                        RepeatMode.QUEUE -> "Wiederholen: Warteschlange"
                        RepeatMode.SONG -> "Wiederholen: Titel"
                    },
                    tint = if (state.repeat == RepeatMode.OFF) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = vm::toggleShuffle) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = if (state.shuffle) "Mischen aus (Originalreihenfolge)" else "Mischen",
                    tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Seekbar
        var dragging by remember { mutableStateOf<Float?>(null) }
        val duration = state.durationMs.coerceAtLeast(1)
        val shownPos = dragging?.let { (it * duration).toLong() } ?: state.positionMs
        Slider(
            value = dragging ?: (state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { vm.seekTo((it * duration).toLong()) }; dragging = null },
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(shownPos), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(state.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))

        // Steuerzeile
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { showLyrics = true }) { Icon(Icons.Filled.Lyrics, contentDescription = "Songtext") }
            IconButton(onClick = vm::previous, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Vorheriger Titel", modifier = Modifier.size(40.dp))
            }
            IconButton(onClick = vm::togglePlayPause, modifier = Modifier.size(80.dp)) {
                Icon(
                    if (state.isPlaying) Icons.Filled.PauseCircle else Icons.Filled.PlayCircle,
                    contentDescription = if (state.isPlaying) "Pause" else "Abspielen",
                    modifier = Modifier.size(72.dp),
                )
            }
            IconButton(onClick = vm::next, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Nächster Titel", modifier = Modifier.size(40.dp))
            }
            IconButton(onClick = onOpenQueue) { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Warteschlange") }
        }
    }

    if (showLyrics) {
        LyricsDialog(title = state.title, songId = state.songId, load = vm::lyrics, onDismiss = { showLyrics = false })
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Info") },
            text = {
                val songId = state.songId
                val details by androidx.compose.runtime.remember(songId) {
                    if (songId != null) vm.songDetails(songId) else kotlinx.coroutines.flow.flowOf(null)
                }.collectAsStateWithLifecycle(null)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val d = details
                    if (d != null) {
                        io.github.mario2712.dropcrate.ui.library.SongInfoContent(d, extra = listOf("Warteschlange" to state.queueName))
                    } else {
                        InfoLine("Titel", state.title)
                        InfoLine("Interpret", state.artist)
                        InfoLine("Album", state.album)
                        InfoLine("Dauer", formatDuration(state.durationMs))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Schließen") } },
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "–", style = MaterialTheme.typography.bodyMedium)
    }
}

/** Entfernt LRC-Zeitstempel wie "[01:23.45]" (LYR-02: synchronisierte Lyrics werden in v1 nur als Text gezeigt). */
fun stripLrcTimestamps(text: String): String =
    text.lines().joinToString("\n") { it.replace(Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]"""), "").trimStart() }

/** Zeigt den eingebetteten Songtext (LYR-01) – wiederverwendbar (Titelbildschirm, Aktionsblatt). */
@Composable
fun LyricsDialog(title: String?, songId: String?, load: suspend (String) -> String?, onDismiss: () -> Unit) {
    var text by remember(songId) { mutableStateOf<String?>(null) }
    var loaded by remember(songId) { mutableStateOf(false) }
    LaunchedEffect(songId) {
        text = songId?.let { load(it) }
        loaded = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: "Songtext") },
        text = {
            Box(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    when {
                        !loaded -> "Lade …"
                        text.isNullOrBlank() -> "Kein eingebetteter Songtext vorhanden."
                        else -> stripLrcTimestamps(text!!)
                    },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
