package io.github.mario2712.dropcrate.data.library

import io.github.mario2712.dropcrate.data.db.FolderSongRow
import io.github.mario2712.dropcrate.util.NaturalOrderComparator

data class FolderEntry(val name: String, val path: String, val songCount: Int)

data class FolderListing(val path: String, val folders: List<FolderEntry>, val songs: List<FolderSongRow>)

/** Baut die Ordneransicht (NAV-04/NAV-05) aus den relativen Pfaden der vorhandenen Dateien. */
object FolderTree {

    /**
     * Inhalt des Ordners [path] ("" = Wurzel): Unterordner natürlich sortiert nach Name
     * (z. B. "2001_…" vor "2010_…"), Songs nach CD-/Track-Nummer, dann Dateiname.
     */
    fun listing(all: List<FolderSongRow>, path: String): FolderListing {
        val normalized = path.trim('/')
        val prefix = if (normalized.isEmpty()) "" else "$normalized/"
        val folderCounts = LinkedHashMap<String, Int>()
        val songs = mutableListOf<FolderSongRow>()
        for (row in all) {
            if (!row.relativePath.startsWith(prefix)) continue
            val rest = row.relativePath.substring(prefix.length)
            val slash = rest.indexOf('/')
            if (slash < 0) {
                songs += row
            } else {
                val name = rest.substring(0, slash)
                folderCounts[name] = (folderCounts[name] ?: 0) + 1
            }
        }
        val folders = folderCounts.entries
            .map { (name, count) -> FolderEntry(name, prefix + name, count) }
            .sortedWith(compareBy(NaturalOrderComparator) { it.name })
        val sortedSongs = songs.sortedWith(
            compareBy<FolderSongRow>({ it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE })
                .thenComparator { a, b -> NaturalOrderComparator.compare(fileName(a.relativePath), fileName(b.relativePath)) },
        )
        return FolderListing(normalized, folders, sortedSongs)
    }

    /** Alle Songs eines Ordners samt Unterordnern, in Anzeigereihenfolge (erst die eigenen Titel, dann die Unterordner). */
    fun songsRecursive(all: List<FolderSongRow>, path: String): List<FolderSongRow> {
        val l = listing(all, path)
        return l.songs + l.folders.flatMap { songsRecursive(all, it.path) }
    }

    fun fileName(relativePath: String): String = relativePath.substringAfterLast('/')

    /** Dateiname ohne Endung („01 - Arrival.mp3“ → „01 - Arrival“) – Ersatz, wenn ein Titel-Tag fehlt (TAG-05). */
    fun titleFromFile(relativePath: String): String {
        val name = fileName(relativePath)
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && name.length - dot in 2..6) name.substring(0, dot) else name
    }

    /** Titel zur Anzeige: Tag, sonst Dateiname ohne Endung. */
    fun displayTitle(title: String?, relativePath: String?): String? =
        title?.takeIf { it.isNotBlank() } ?: relativePath?.let(::titleFromFile)

    fun displayName(path: String): String = path.trim('/').substringAfterLast('/').ifEmpty { "Musik" }

    fun parent(path: String): String = path.trim('/').substringBeforeLast('/', "")
}
