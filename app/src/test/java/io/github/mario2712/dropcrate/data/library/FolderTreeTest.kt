package io.github.mario2712.dropcrate.data.library

import io.github.mario2712.dropcrate.data.db.FolderSongRow
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderTreeTest {

    private fun row(path: String, track: Int? = null, disc: Int? = null) =
        FolderSongRow("id-$path", path, null, null, track, disc, 0, null)

    private val rows = listOf(
        row("Avenged Sevenfold/2010_Nightmare/01.mp3", 1),
        row("Avenged Sevenfold/2001_Sounding the Seventh Trumpet/02.mp3", 2),
        row("Avenged Sevenfold/2001_Sounding the Seventh Trumpet/01.mp3", 1),
        row("Avenged Sevenfold/2005_City of Evil/10.mp3", 10),
        row("Avenged Sevenfold/2005_City of Evil/2.mp3", 2),
        row("Dire Straits/Brothers in Arms.mp3"),
        row("loose.mp3"),
    )

    @Test
    fun `root lists top level folders and loose files`() {
        val l = FolderTree.listing(rows, "")
        assertEquals(listOf("Avenged Sevenfold", "Dire Straits"), l.folders.map { it.name })
        assertEquals(listOf(5, 1), l.folders.map { it.songCount })
        assertEquals(listOf("loose.mp3"), l.songs.map { it.relativePath })
    }

    @Test
    fun `year prefixed album folders are chronological`() {
        val l = FolderTree.listing(rows, "Avenged Sevenfold")
        assertEquals(
            listOf("2001_Sounding the Seventh Trumpet", "2005_City of Evil", "2010_Nightmare"),
            l.folders.map { it.name },
        )
        assertEquals("Avenged Sevenfold/2005_City of Evil", l.folders[1].path)
    }

    @Test
    fun `songs sorted by track number`() {
        val l = FolderTree.listing(rows, "Avenged Sevenfold/2005_City of Evil/")
        assertEquals(listOf(2, 10), l.songs.map { it.trackNo })
    }

    @Test
    fun `songs without track use natural filename order and disc comes first`() {
        val r = listOf(
            row("A/10 b.mp3"), row("A/2 a.mp3"),
            row("A/d2.mp3", track = 1, disc = 2), row("A/d1.mp3", track = 5, disc = 1),
        )
        val l = FolderTree.listing(r, "A")
        // fehlende CD-Nummer zählt als CD 1
        assertEquals(listOf("A/d1.mp3", "A/2 a.mp3", "A/10 b.mp3", "A/d2.mp3"), l.songs.map { it.relativePath })
    }

    @Test
    fun `missing disc number sorts like disc 1`() {
        val r = listOf(row("A/whoa.mp3", track = 7), row("A/all.mp3", track = 1, disc = 1), row("A/pressure.mp3", track = 2, disc = 1))
        assertEquals(listOf("A/all.mp3", "A/pressure.mp3", "A/whoa.mp3"), FolderTree.listing(r, "A").songs.map { it.relativePath })
    }

    @Test
    fun `prefix must match whole folder name`() {
        val r = listOf(row("Rock/a.mp3"), row("Rockabilly/b.mp3"))
        assertEquals(listOf("Rock/a.mp3"), FolderTree.listing(r, "Rock").songs.map { it.relativePath })
    }

    @Test
    fun `path helpers`() {
        assertEquals("2005_City of Evil", FolderTree.displayName("Avenged Sevenfold/2005_City of Evil"))
        assertEquals("Musik", FolderTree.displayName(""))
        assertEquals("Avenged Sevenfold", FolderTree.parent("Avenged Sevenfold/2005_City of Evil"))
        assertEquals("", FolderTree.parent("Avenged Sevenfold"))
        assertEquals("01.mp3", FolderTree.fileName("a/b/01.mp3"))
    }

    @Test
    fun `title from file name without extension`() {
        assertEquals("01 - Arrival", FolderTree.titleFromFile("2012_The Avengers/01 - Arrival.mp3"))
        assertEquals("Mr. Brightside", FolderTree.titleFromFile("Mr. Brightside.MP3"))
        assertEquals("Ohne Endung", FolderTree.titleFromFile("A/Ohne Endung"))
        assertEquals("Titel", FolderTree.displayTitle("Titel", "a.mp3"))
        assertEquals("a", FolderTree.displayTitle("  ", "x/a.mp3"))
        assertEquals(null, FolderTree.displayTitle(null, null))
    }

    @Test
    fun `songs recursive include subfolders in display order`() {
        val r = listOf(row("A/x.mp3"), row("A/2009_Sub/b.mp3", track = 2), row("A/2009_Sub/a.mp3", track = 1), row("A/2001_Old/z.mp3"), row("B/other.mp3"))
        assertEquals(
            listOf("A/x.mp3", "A/2001_Old/z.mp3", "A/2009_Sub/a.mp3", "A/2009_Sub/b.mp3"),
            FolderTree.songsRecursive(r, "A").map { it.relativePath },
        )
    }
}
