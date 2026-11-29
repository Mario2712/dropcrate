package io.github.mario2712.dropcrate.data.dropbox

import io.github.mario2712.dropcrate.data.tags.ByteArraySource
import io.github.mario2712.dropcrate.data.tags.Mp3Analyzer
import io.github.mario2712.dropcrate.data.tags.TestAudio
import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DropboxPathsTest {

    @Test
    fun `normalize root`() {
        assertEquals("/Medien/Musik", DropboxPaths.normalizeRoot("Medien/Musik/"))
        assertEquals("/Medien/Musik", DropboxPaths.normalizeRoot(" /Medien/Musik "))
        assertEquals("", DropboxPaths.normalizeRoot("/"))
    }

    @Test
    fun `relative path keeps original case and ignores other folders`() {
        assertEquals(
            "Avenged Sevenfold/2005_City of Evil/01 Beast.mp3",
            DropboxPaths.relativePath(
                "/Medien/MusikDebug",
                "/medien/musikdebug/avenged sevenfold/2005_city of evil/01 beast.mp3",
                "/Medien/MusikDebug/Avenged Sevenfold/2005_City of Evil/01 Beast.mp3",
            ),
        )
        assertNull(DropboxPaths.relativePath("/Medien/Musik", "/medien/musikdebug/a.mp3", "/Medien/MusikDebug/a.mp3"))
        assertNull(DropboxPaths.relativePath("/Medien/Musik", "/medien/musik", "/Medien/Musik"))
    }

    @Test
    fun `write guard only allows paths below root`() {
        val root = "/Medien/MusikDebug"
        assertTrue(DropboxPaths.isWriteAllowed("/Medien/MusikDebug/A/b.mp3", root))
        assertTrue(DropboxPaths.isWriteAllowed("/medien/musikdebug/A/b.mp3", root))
        assertFalse(DropboxPaths.isWriteAllowed("/Medien/Musik/A/b.mp3", root))
        assertFalse(DropboxPaths.isWriteAllowed("/Medien/MusikDebugX/b.mp3", root))
        assertFalse(DropboxPaths.isWriteAllowed("/Medien/MusikDebug", root))
        assertFalse(DropboxPaths.isWriteAllowed("/Medien/MusikDebug/../Musik/b.mp3", root))
        assertFalse(DropboxPaths.isWriteAllowed("/anything.mp3", ""))
        assertTrue(DropboxPaths.isWriteAllowed("/Medien/Backups/x.zip", root, extraAllowed = listOf("/Medien/Backups")))
    }

    @Test
    fun `audio file filter`() {
        assertTrue(DropboxPaths.isAudioFile("Song.MP3"))
        assertFalse(DropboxPaths.isAudioFile("cover.jpg"))
        assertFalse(DropboxPaths.isAudioFile(".hidden.mp3"))
    }

    @Test
    fun `range source returns same bytes as direct access`() {
        val data = ByteArray(1_000_000) { (it * 7 % 251).toByte() }
        val src = RangeByteSource(data.size.toLong(), blockSize = 4096) { start, len -> data.copyOfRange(start.toInt(), start.toInt() + len) }
        val direct = ByteArraySource(data)
        for ((pos, len) in listOf(0L to 10, 4090L to 20, 999_990L to 50, 123_456L to 70_000, 5_000_000L to 10, 0L to 0)) {
            assertArrayEquals("pos=$pos len=$len", direct.read(pos, len), src.read(pos, len))
        }
    }

    @Test
    fun `range source caches blocks`() {
        val data = ByteArray(600_000)
        val src = RangeByteSource(data.size.toLong(), blockSize = 256 * 1024) { start, len -> data.copyOfRange(start.toInt(), start.toInt() + len) }
        src.read(0, 10)
        src.read(100, 1000)
        assertEquals(1, src.requestCount)
        src.read(300_000, 10) // Block 1 (ab 262144)
        assertEquals(2, src.requestCount)
        src.read(0, 600_000)
        assertEquals(3, src.requestCount)
    }

    @Test
    fun `mp3 analysis over range source needs only a few requests`() {
        val tag = TestAudio.tag(
            3,
            listOf(Frame("TIT2", textFrameData(0, "Remote")), Frame("APIC", apicData(ByteArray(50_000) { 1 }))),
            padding = 2000,
        )
        val file = tag + TestAudio.audioStream(2000) + TestAudio.id3v1("x")
        val src = RangeByteSource(file.size.toLong()) { start, len -> file.copyOfRange(start.toInt(), start.toInt() + len) }
        val remote = Mp3Analyzer.analyze(src)
        val local = Mp3Analyzer.analyze(ByteArraySource(file))
        assertEquals("Remote", remote.tags.title)
        assertEquals(local.audioFingerprint, remote.audioFingerprint)
        assertEquals(local.audio, remote.audio)
        assertTrue("requests=${src.requestCount}", src.requestCount <= 4)
    }

    @Test(expected = java.io.IOException::class)
    fun `short responses are rejected instead of yielding empty data`() {
        val src = RangeByteSource(1_000_000, blockSize = 4096) { _, _ -> ByteArray(0) }
        src.read(0, 10)
    }

    @Test
    fun `longer responses are truncated to the requested block`() {
        val data = ByteArray(10_000) { it.toByte() }
        val src = RangeByteSource(data.size.toLong(), blockSize = 4096) { _, _ -> data } // Server ignoriert Range
        assertArrayEquals(data.copyOfRange(0, 100), src.read(0, 100))
    }
}
