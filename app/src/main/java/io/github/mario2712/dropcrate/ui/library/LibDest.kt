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
    data object Stats : LibDest
    data object Compilations : LibDest
    /** Songs mit mehreren Dateien derselben Quelle (Dubletten bzw. Fehlzuordnungen). */
    data object Duplicates : LibDest
    /** Dateien, die nicht verarbeitet werden können (anderes Format, nicht lesbar). */
    data object Skipped : LibDest

    /** Statistik: Alben, aus denen noch nichts gehört wurde. */
    data object UnheardAlbums : LibDest

    /** Jahresrückblick („Wrapped“). */
    data object Wrapped : LibDest
    /** Alle Einzeltitel-Hüllen eines Künstlers, zusammengefasst (z. B. „Non-Album Tracks 2010 … 2023“). */
    data class ArtistSingles(val personId: Long, val name: String, val role: PersonRole) : LibDest
    data class TagIssueList(val kind: TagIssue) : LibDest
}

/** Aktionen, die Bibliotheks-Screens auslösen können. */
@androidx.compose.runtime.Stable
class LibraryActions(
    val navigate: (LibDest) -> Unit,
    val back: () -> Unit,
    /** Spielt die Liste [songIds] ab Position [index] als Queue aus [source]. */
    val onPlay: (source: QueueSource, songIds: List<String>, index: Int) -> Unit,
    /** „Alle abspielen“ ([shuffle] = false) bzw. „Zufällig“ für eine ganze Liste. */
    val onPlayAll: (source: QueueSource, songIds: List<String>, shuffle: Boolean) -> Unit = { _, _, _ -> },
    /** Alle vorhandenen Songs zufällig abspielen. */
    val onShuffleAll: () -> Unit = {},
    /** „Als nächstes abspielen“ ([next] = true) oder „Zur Warteschlange hinzufügen“. */
    val onAddToQueue: (songIds: List<String>, next: Boolean, label: String) -> Unit,
    /** Öffnet die Auswahl „Zu Playlist hinzufügen“. */
    val onAddToPlaylist: (songIds: List<String>) -> Unit,
    val onToggleFavorite: (songId: String) -> Unit,
    /** Öffnet den Tag-Editor für einen oder mehrere Songs. */
    val onEditTags: (songIds: List<String>) -> Unit,
    /** „Genre → Sammlung verschieben“ (COL-03). */
    val onGenreToCollection: (genreId: Long, name: String) -> Unit,
    /** Öffnet das Aktionsblatt eines Songs (Long-Press); [extras] = zusätzliche, kontextabhängige Aktionen. */
    val openSongSheet: (songId: String, extras: List<SheetAction>) -> Unit = { _, _ -> },
) {
    fun songSheet(songId: String, extras: List<SheetAction> = emptyList()): () -> Unit = { openSongSheet(songId, extras) }
}

/** Zusätzliche Aktion im Song-Aktionsblatt. */
class SheetAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val onClick: () -> Unit)

