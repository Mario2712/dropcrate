package io.github.mario2712.dropcrate.data.dropbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TransferHelpersTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `empty parent folders are removed up to but not including the root`() {
        val root = tmp.newFolder("Musik")
        val album = File(root, "Dire Straits/1985_Brothers in Arms").apply { mkdirs() }
        val other = File(root, "Other").apply { mkdirs() }
        deleteEmptyParents(album, root)
        assertFalse(album.exists())
        assertFalse(File(root, "Dire Straits").exists())
        assertTrue(root.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `folders with remaining files stay`() {
        val root = tmp.newFolder("Musik")
        val artist = File(root, "Artist").apply { mkdirs() }
        File(artist, "cover.jpg").writeText("x")
        val album = File(artist, "Album").apply { mkdirs() }
        deleteEmptyParents(album, root)
        assertFalse(album.exists())
        assertTrue(artist.exists())
    }

    @Test
    fun `never touches anything outside the root`() {
        val outside = tmp.newFolder("Elsewhere", "Empty")
        val root = tmp.newFolder("Musik")
        deleteEmptyParents(outside, root)
        assertTrue(outside.exists())
    }

    @Test
    fun `parses upload response`() {
        val up = UploadedFile.parse(
            """{"name":"Beijing Bass.mp3","path_lower":"/medien/musikdebug/test/beijing bass.mp3","path_display":"/Medien/MusikDebug/Test/Beijing Bass.mp3",
               "id":"id:abc","client_modified":"2026-11-29T15:00:00Z","server_modified":"2026-11-29T15:00:01Z","rev":"015f","size":12345,
               "content_hash":"deadbeef","is_downloadable":true}""",
        )
        assertEquals("id:abc", up.id)
        assertEquals("015f", up.rev)
        assertEquals(12345L, up.size)
        assertEquals("deadbeef", up.contentHash)
        assertEquals(java.time.Instant.parse("2026-11-29T15:00:01Z").toEpochMilli(), up.serverModified)
        assertEquals("Test/Beijing Bass.mp3", DropboxPaths.relativePath("/Medien/MusikDebug", up.pathLower, up.pathDisplay))
    }
}
