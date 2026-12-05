package io.github.mario2712.dropcrate.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SkippedFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `recognises other audio formats only`() {
        assertTrue(SkippedFiles.isUnsupportedAudio("Mein Herz brennt.wma"))
        assertTrue(SkippedFiles.isUnsupportedAudio("a.FLAC"))
        assertFalse(SkippedFiles.isUnsupportedAudio("a.mp3"))
        assertFalse(SkippedFiles.isUnsupportedAudio("cover.jpg"))
        assertFalse(SkippedFiles.isUnsupportedAudio(".hidden.wma"))
    }

    @Test
    fun `walker lists unsupported files relative and sorted`() {
        val root = tmp.newFolder("Musik")
        File(root, "Rammstein/2001_Mutter").mkdirs()
        File(root, "Rammstein/2001_Mutter/01_Mein Herz brennt.wma").writeText("x")
        File(root, "Rammstein/2001_Mutter/02_Links.mp3").writeText("x")
        File(root, "A.flac").writeText("x")
        File(root, ".versteckt").mkdirs()
        File(root, ".versteckt/b.wma").writeText("x")
        assertEquals(listOf("A.flac", "Rammstein/2001_Mutter/01_Mein Herz brennt.wma"), LocalFileWalker.unsupported(root))
    }
}
