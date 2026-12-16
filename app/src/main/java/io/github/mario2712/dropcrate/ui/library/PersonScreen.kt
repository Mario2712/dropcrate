package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.db.SongRow
import io.github.mario2712.dropcrate.data.library.SingleTracks
import io.github.mario2712.dropcrate.data.queue.QueueSource
import io.github.mario2712.dropcrate.util.NaturalOrderComparator
import java.io.File

/** Sortierung der Titelliste auf der Interpretenseite. */
enum class PersonSongSort(val label: String) { ALBUM("Nach Album"), TITLE("A–Z"), MOST_PLAYED("Meistgespielt") }

/**
 * Interpreten-, Album-Künstler- und Komponistenseite: Kopf aus einem Mosaik der Albumcover mit Kennzahlen,
 * „Deine Lieblinge“, Alben, Gastauftritte, Kompilationen, „Mit anderen“ und alle Titel mit Sortierung.
 */
@Composable
fun PersonDetail(vm: LibraryViewModel, dest: LibDest.Person, actions: LibraryActions) {
    val albums by remember(dest) { vm.albumsOfPerson(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyList())
    val songs by remember(dest) { vm.songsOfPerson(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyList())
    val playCounts by remember(dest) { vm.playCountsOfPerson(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyMap())
    val collaboratorsAll by remember(dest) { vm.collaborators(dest.personId, dest.role) }.collectAsStateWithLifecycle(emptyList())
    val mainAlbumIds by remember(dest) { vm.mainArtistAlbumIds(dest.personId) }.collectAsStateWithLifecycle(emptySet())
    val comp by vm.compilations.collectAsStateWithLifecycle()
    val singles by vm.singleTracks.collectAsStateWithLifecycle()
    var sort by rememberSaveable { mutableStateOf(PersonSongSort.ALBUM) }
    var menuOpen by remember { mutableStateOf(false) }

    val roleLabel = when (dest.role) {
        PersonRole.ARTIST -> "Interpret"
        PersonRole.ALBUM_ARTIST -> "Album-Künstler"
        PersonRole.COMPOSER -> "Komponist"
        PersonRole.LYRICIST -> "Songtexter"
    }
    val type = when (dest.role) {
        PersonRole.ARTIST, PersonRole.LYRICIST -> QueueSourceType.ARTIST
        PersonRole.ALBUM_ARTIST -> QueueSourceType.ALBUM_ARTIST
        PersonRole.COMPOSER -> QueueSourceType.COMPOSER
    }
    val source = QueueSource(type, dest.personId.toString(), dest.name)
    val groups = remember(albums, comp, singles, dest) { groupPersonAlbums(albums, dest, comp, singles) }
    // Alben anderer Album-Künstler: als Hauptinterpret eines Titels („Auf Alben anderer“) oder nur als „feat.“ (Gastauftritte)
    val (onOthers, guestOnly) = remember(groups, mainAlbumIds) { groups.guest.partition { it.albumId in mainAlbumIds } }
    val collaborators = remember(collaboratorsAll, comp) { collaboratorsAll.filterNot { comp.isCompilationArtist(it.name) } }
    val favorites = remember(songs, playCounts) {
        songs.filter { (playCounts[it.songId] ?: 0) > 0 }.sortedByDescending { playCounts[it.songId] ?: 0 }.take(5)
    }
    val shown: List<SongRow> = remember(songs, sort, playCounts) {
        when (sort) {
            PersonSongSort.ALBUM -> songs
            PersonSongSort.TITLE -> songs.sortedWith(compareBy(NaturalOrderComparator) { it.title ?: it.relativePath.orEmpty() })
            PersonSongSort.MOST_PLAYED -> songs.sortedByDescending { playCounts[it.songId] ?: 0 }
        }
    }
    val ids = shown.map { it.songId }
    RegisterSelectable(ids)
    val covers = remember(groups) {
        (groups.own + groups.singles + groups.guest + groups.compilations).mapNotNull { it.coverKey }.distinct().take(4).mapNotNull { vm.coverFile(it) }
    }
    val totalPlays = playCounts.values.sum()
    val albumCount = groups.own.size

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth().height(250.dp)) {
                CoverMosaic(covers, Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.25f),
                            0.55f to Color.Black.copy(alpha = 0.45f),
                            1f to MaterialTheme.colorScheme.background,
                        ),
                    ),
                )
                IconButton(onClick = actions.back, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück", tint = Color.White)
                }
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Optionen", tint = Color.White) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Alle Titel bearbeiten") }, onClick = { menuOpen = false; actions.onEditTags(songs.map { it.songId }) })
                    }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(
                        dest.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White,
                    )
                    Text(
                        listOfNotNull(
                            roleLabel,
                            songCountLabel(songs.size),
                            albumCount.takeIf { it > 0 }?.let { if (it == 1) "1 Album" else "$it Alben" },
                            songs.sumOf { it.durationMs }.takeIf { it > 0 }?.let(::formatTotalDuration),
                            totalPlays.takeIf { it > 0 }?.let { "$it× gehört" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
        item(key = "play") {
            PlayAllBar(songs.size, { actions.onPlayAll(source, songs.map { it.songId }, false) }, { actions.onPlayAll(source, songs.map { it.songId }, true) })
        }
        if (favorites.isNotEmpty()) {
            item(key = "fav-title") { SectionTitleWithHint("Deine Lieblinge", "meistgespielt") }
            itemsIndexed(favorites, key = { _, s -> "fav-" + s.songId }) { index, s ->
                FavoriteRow(vm, s, playCounts[s.songId] ?: 0, onMore = actions.songSheet(s.songId)) {
                    actions.onPlay(QueueSource(type, "fav-${dest.personId}", "${dest.name} – Lieblinge"), favorites.map { it.songId }, index)
                }
            }
        }
        val singlesTile = groups.singles.takeIf { it.isNotEmpty() }?.let { s ->
            SinglesTile(
                label = singles.label,
                years = SingleTracks.yearRange(s.mapNotNull { SingleTracks.yearOf(it.title, it.year) }),
                songCount = s.sumOf { it.songCount },
                onClick = { actions.navigate(LibDest.ArtistSingles(dest.personId, dest.name, dest.role)) },
            )
        }
        if (groups.own.isNotEmpty() || singlesTile != null) {
            item(key = "albums-title") { SectionTitleWithHint("Alben", "chronologisch") }
            item(key = "albums") { AlbumStrip(vm, chronological(groups.own), actions, singlesTile) }
        }
        if (onOthers.isNotEmpty()) {
            item(key = "others-title") { SectionTitle("Auf Alben anderer") }
            item(key = "others") { AlbumStrip(vm, chronological(onOthers), actions) }
        }
        if (guestOnly.isNotEmpty()) {
            item(key = "guest-title") { SectionTitle("Gastauftritte") }
            item(key = "guest") { AlbumStrip(vm, chronological(guestOnly), actions) }
        }
        if (groups.compilations.isNotEmpty()) {
            item(key = "comp-title") { SectionTitle("Auf Kompilationen") }
            item(key = "comp") { AlbumStrip(vm, chronological(groups.compilations), actions) }
        }
        if (collaborators.isNotEmpty()) {
            item(key = "collab-title") { SectionTitleWithHint("Mit anderen", "gemeinsame Titel") }
            item(key = "collab") {
                LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    items(collaborators, key = { it.id }) { c ->
                        Column(
                            Modifier.width(88.dp).clickable {
                                val role = if (dest.role == PersonRole.COMPOSER || dest.role == PersonRole.LYRICIST) PersonRole.COMPOSER else PersonRole.ARTIST
                                actions.navigate(LibDest.Person(c.id, c.name, role))
                            }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val file = c.coverKey?.let { vm.coverFile(it) }
                            Box(Modifier.size(68.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                if (file != null) {
                                    AsyncImage(model = file, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(c.name, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            Text(songCountLabel(c.songCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item(key = "songs-title") { SectionTitle("Alle Titel") }
        item(key = "songs-sort") { ChipRow(PersonSongSort.entries.map { it to it.label }, sort) { sort = it } }
        itemsIndexed(shown, key = { _, s -> s.songId }) { index, song ->
            SongRowItem(vm, song, actions.songSheet(song.songId)) { actions.onPlay(source, ids, index) }
        }
    }
}

/** Kopfbild aus bis zu vier Albumcovern; ohne Cover ein Farbverlauf. */
@Composable
private fun CoverMosaic(covers: List<File>, modifier: Modifier) {
    when {
        covers.isEmpty() -> Box(
            modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), Color(0xFF0E1512)))),
        )
        covers.size == 1 -> AsyncImage(model = covers[0], contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        covers.size < 4 -> Row(modifier) {
            covers.take(2).forEach { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight()) }
        }
        else -> Column(modifier) {
            listOf(covers.subList(0, 2), covers.subList(2, 4)).forEach { rowCovers ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    rowCovers.forEach { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitleWithHint(title: String, hint: String) {
    Row(Modifier.fillMaxWidth().padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Box(Modifier.weight(1f)) { SectionTitle(title) }
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FavoriteRow(vm: LibraryViewModel, song: SongRow, plays: Int, onMore: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(vm.coverFile(song.coverKey), size = 44.dp, fallback = androidx.compose.material.icons.Icons.Filled.Person)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                io.github.mario2712.dropcrate.data.library.FolderTree.displayTitle(song.title, song.relativePath) ?: "",
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            song.albumTitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Text("$plays×", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        IconButton(onClick = onMore) { Icon(Icons.Filled.MoreVert, contentDescription = "Song-Menü", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
