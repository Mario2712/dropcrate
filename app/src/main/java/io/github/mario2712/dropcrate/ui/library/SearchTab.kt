package io.github.mario2712.dropcrate.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.mario2712.dropcrate.data.db.NamedCountRow
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.db.QueueSourceType
import io.github.mario2712.dropcrate.data.queue.QueueSource
import kotlinx.coroutines.delay

/** Globale Suche (NAV-06) über Titel, Interpreten, Alben, Komponisten, Genres, Sammlungen und Dateinamen. */
@Composable
fun SearchTab(vm: LibraryViewModel, actions: LibraryActions) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(SearchResults()) }
    LaunchedEffect(query) {
        delay(250) // Entprellen beim Tippen
        results = vm.search(query)
    }
    Column(Modifier.fillMaxSize()) {
        FilterBar<Unit>(query, { query = it }, placeholder = "Titel, Interpret, Album, Genre …")
        RegisterSelectable(results.songs.map { it.songId })
        when {
            query.trim().length < 2 -> EmptyHint("Mindestens 2 Zeichen eingeben.")
            results.isEmpty -> EmptyHint("Keine Treffer.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                if (results.songs.isNotEmpty()) {
                    item { SectionTitle("Titel") }
                    val source = QueueSource(QueueSourceType.SEARCH, null, query.trim())
                    val ids = results.songs.map { it.songId }
                    itemsIndexed(results.songs, key = { _, s -> "s" + s.songId }) { index, song ->
                        SongItem(
                            title = song.title,
                            relativePath = song.relativePath,
                            subtitle = listOfNotNull(song.artistDisplay, song.albumTitle).joinToString(" · "),
                            durationMs = song.durationMs,
                            cover = vm.coverFile(song.coverKey),
                            showCover = true,
                            remote = song.onlyDropbox,
                            cached = song.cached,
                            songId = song.songId,
                            onLongClick = actions.songSheet(song.songId),
                            onClick = { actions.onPlay(source, ids, index) },
                        )
                    }
                }
                if (results.albums.isNotEmpty()) {
                    item { SectionTitle("Alben") }
                    items(results.albums, key = { "a" + it.albumId }) { a ->
                        NamedItem(a.title, listOfNotNull(io.github.mario2712.dropcrate.data.tags.MultiValueSplitter.displayNames(a.albumArtistDisplay), a.year?.toString()).joinToString(" · "), Icons.Filled.Album) {
                            actions.navigate(LibDest.Album(a.albumId, a.title))
                        }
                    }
                }
                personSection("Interpreten", "i", results.artists, PersonRole.ARTIST, actions)
                personSection("Album-Künstler", "k", results.albumArtists, PersonRole.ALBUM_ARTIST, actions)
                personSection("Komponisten", "c", results.composers, PersonRole.COMPOSER, actions)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.personSection(
    title: String,
    keyPrefix: String,
    rows: List<NamedCountRow>,
    role: PersonRole,
    actions: LibraryActions,
) {
    if (rows.isEmpty()) return
    item { SectionTitle(title) }
    items(rows, key = { keyPrefix + it.id }) { p ->
        NamedItem(p.name, songCountLabel(p.songCount), Icons.Filled.Person) { actions.navigate(LibDest.Person(p.id, p.name, role)) }
    }
}
