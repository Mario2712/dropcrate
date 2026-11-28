package io.github.mario2712.dropcrate.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFileWalkerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(path: String, size: Int = 10) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }

    @Test
    fun `finds mp3 files recursively with relative paths`() {
        file("Avenged Sevenfold/2005_City of Evil/01.mp3")
        file("Avenged Sevenfold/2005_City of Evil/02.MP3")
        file("Dire Straits/Brothers.mp3", size = 5)
        val result = LocalFileWalker.walk(tmp.root)
        assertEquals(
            listOf("Avenged Sevenfold/2005_City of Evil/01.mp3", "Avenged Sevenfold/2005_City of Evil/02.MP3", "Dire Straits/Brothers.mp3"),
            result.map { it.relativePath },
        )
        assertEquals(5L, result.last().size)
    }

    @Test
    fun `ignores other files and hidden folders`() {
        file("a/cover.jpg")
        file("a/notes.txt")
        file(".thumbnails/x.mp3")
        file("a/.hidden.mp3")
        file("a/ok.mp3")
        assertEquals(listOf("a/ok.mp3"), LocalFileWalker.walk(tmp.root).map { it.relativePath })
    }

    @Test
    fun `missing root yields empty list`() {
        assertTrue(LocalFileWalker.walk(File(tmp.root, "does-not-exist")).isEmpty())
    }

    @Test
    fun `settings separator input parsing`() {
        assertEquals(listOf(",", ";", "/", "|", "&", "ft.", "feat."), LibrarySettings.parseUserInput(" ,  ; / | & ft. feat. ;"))
        assertEquals(", ; ft.", LibrarySettings.formatForUser(listOf(",", ";", "ft.")))
        assertEquals(listOf("a", "b"), LibrarySettings.decode(LibrarySettings.encode(listOf(" a ", "b", "a", ""))))
    }
}
