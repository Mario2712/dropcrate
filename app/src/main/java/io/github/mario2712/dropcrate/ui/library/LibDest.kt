package io.github.mario2712.dropcrate.ui.library

import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.queue.QueueSource

/** Ziele innerhalb eines Bibliotheks-Tabs. Jeder Tab hat seinen eigenen Zurück-Stapel. */
sealed interface LibDest {
    data object Root : LibDest
    data class Folder(val path: String) : LibDest
    data class Album(val albumId: Long, val title: String) : LibDest
    data class Person(val personId: Long, val name: String, val role: PersonRole) : LibDest
    data class Genre(val genreId: Long, val name: String) : LibDest
    data class Collection(val collectionId: Long, val name: String) : LibDest
    data class Smart(val kind: SmartList) : LibDest
    data class Playlist(val playlistId: Long, val name: String) : LibDest
}

/** Aktionen, die Bibliotheks-Screens auslösen können. */
class LibraryActions(
    val navigate: (LibDest) -> Unit,
    val back: () -> Unit,
    /** Spielt die Liste [songIds] ab Position [index] als Queue aus [source]. */
    val onPlay: (source: QueueSource, songIds: List<String>, index: Int) -> Unit,
    /** „Als nächstes abspielen“ ([next] = true) oder „Zur Warteschlange hinzufügen“. */
    val onAddToQueue: (songIds: List<String>, next: Boolean, label: String) -> Unit,
    /** Öffnet die Auswahl „Zu Playlist hinzufügen“. */
    val onAddToPlaylist: (songIds: List<String>) -> Unit,
    val onToggleFavorite: (songId: String) -> Unit,
    /** Öffnet den Tag-Editor für einen oder mehrere Songs. */
    val onEditTags: (songIds: List<String>) -> Unit,
    /** „Genre → Sammlung verschieben“ (COL-03). */
    val onGenreToCollection: (genreId: Long, name: String) -> Unit,
) {
    /** Kontextmenü für einen einzelnen Song (Long-Press). */
    fun songMenu(songId: String, label: String): List<Pair<String, () -> Unit>> = listOf(
        "Als nächstes abspielen" to { onAddToQueue(listOf(songId), true, label) },
        "Zur Warteschlange hinzufügen" to { onAddToQueue(listOf(songId), false, label) },
        "Zu Playlist hinzufügen …" to { onAddToPlaylist(listOf(songId)) },
        "Favorit an/aus" to { onToggleFavorite(songId) },
        "Tags bearbeiten" to { onEditTags(listOf(songId)) },
    )
}
