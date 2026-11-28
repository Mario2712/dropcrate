package io.github.mario2712.dropcrate.data.tags

import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Mp3AnalyzerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val audio = TestAudio.audioStream(50, seed = 3)

    private fun file(tagBytes: ByteArray = ByteArray(0), v1: ByteArray = ByteArray(0)) = tagBytes + audio + v1

    @Test
    fun `analyzes tags and audio together`() {
        val tag = TestAudio.tag(4, listOf(Frame("TIT2", textFrameData(3, "Song")), Frame("TPE1", textFrameData(3, "A; B"))))
        val a = Mp3Analyzer.analyze(ByteArraySource(file(tag)))
        assertEquals("Song", a.tags.title)
        assertEquals(listOf("A; B"), a.tags.artists)
        assertEquals(4, a.id3v2Version)
        assertEquals(tag.size, a.id3v2Size)
        assertEquals(tag.size.toLong(), a.audio!!.audioStart)
        assertNotNull(a.audioFingerprint)
        assertEquals(40, a.audioFingerprint!!.length)
    }

    @Test
    fun `fingerprint is stable when only tags change`() {
        val plain = Mp3Analyzer.analyze(ByteArraySource(file()))
        val tagged = Mp3Analyzer.analyze(
            ByteArraySource(
                file(
                    TestAudio.tag(
                        3,
                        listOf(Frame("TIT2", textFrameData(0, "New Title")), Frame("APIC", apicData(ByteArray(5000) { 1 }))),
                        padding = 2048,
                    ),
                    TestAudio.id3v1("v1 title"),
                ),
            ),
        )
        val retagged = Mp3Analyzer.analyze(
            ByteArraySource(file(TestAudio.tag(4, listOf(Frame("TIT2", textFrameData(3, "Other"))), padding = 10))),
        )
        assertEquals(plain.audioFingerprint, tagged.audioFingerprint)
        assertEquals(plain.audioFingerprint, retagged.audioFingerprint)
    }

    @Test
    fun `fingerprint differs for different audio`() {
        val a = Mp3Analyzer.analyze(ByteArraySource(TestAudio.audioStream(50, seed = 3)))
        val b = Mp3Analyzer.analyze(ByteArraySource(TestAudio.audioStream(50, seed = 4)))
        val c = Mp3Analyzer.analyze(ByteArraySource(TestAudio.audioStream(51, seed = 3)))
        assertNotEquals(a.audioFingerprint, b.audioFingerprint)
        assertNotEquals(a.audioFingerprint, c.audioFingerprint)
    }

    @Test
    fun `fingerprint only reads the configured prefix of long audio`() {
        // Zwei lange Streams, die sich erst nach 256 KB unterscheiden, aber gleich lang sind → gleicher Fingerabdruck
        val prefix = TestAudio.audioStream(700, seed = 1) // ~292 KB
        val a = prefix + TestAudio.audioStream(10, seed = 5)
        val b = prefix + TestAudio.audioStream(10, seed = 6)
        assertEquals(
            Mp3Analyzer.analyze(ByteArraySource(a)).audioFingerprint,
            Mp3Analyzer.analyze(ByteArraySource(b)).audioFingerprint,
        )
    }

    @Test
    fun `file without audio still returns tags`() {
        val tag = TestAudio.tag(3, listOf(Frame("TIT2", textFrameData(0, "Only Tag"))))
        val a = Mp3Analyzer.analyze(ByteArraySource(tag))
        assertEquals("Only Tag", a.tags.title)
        assertNull(a.audio)
        assertNull(a.audioFingerprint)
    }

    @Test
    fun `works with real files via FileByteSource`() {
        val tag = TestAudio.tag(3, listOf(Frame("TIT2", textFrameData(0, "From Disk"))))
        val f = tmp.newFile("song.mp3").apply { writeBytes(file(tag, TestAudio.id3v1("x"))) }
        FileByteSource(f).use { src ->
            val a = Mp3Analyzer.analyze(src)
            assertEquals("From Disk", a.tags.title)
            assertEquals(Mp3Analyzer.analyze(ByteArraySource(file())).audioFingerprint, a.audioFingerprint)
        }
    }

    @Test
    fun `ByteArraySource bounds`() {
        val s = ByteArraySource(byteArrayOf(1, 2, 3))
        assertEquals(0, s.read(5, 2).size)
        assertEquals(1, s.read(2, 10).size)
        assertEquals(0, s.read(-1, 2).size)
        assertEquals(0, s.read(0, 0).size)
    }
}
