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
}

/** Aktionen, die Bibliotheks-Screens auslösen können. */
class LibraryActions(
    val navigate: (LibDest) -> Unit,
    val back: () -> Unit,
    /** Spielt die Liste [songIds] ab Position [index] als Queue aus [source]. */
    val onPlay: (source: QueueSource, songIds: List<String>, index: Int) -> Unit,
)
