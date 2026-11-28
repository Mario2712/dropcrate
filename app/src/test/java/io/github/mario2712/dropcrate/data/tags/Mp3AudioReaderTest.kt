package io.github.mario2712.dropcrate.data.tags

import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3AudioReaderTest {

    @Test
    fun `parses MPEG1 layer III header`() {
        val h = MpegFrameHeader.parse(TestAudio.header(9), 0)!!
        assertEquals(1, h.version)
        assertEquals(3, h.layer)
        assertEquals(128, h.bitrateKbps)
        assertEquals(44100, h.sampleRate)
        assertEquals(2, h.channels)
        assertEquals(1152, h.samplesPerFrame)
        assertEquals(417, h.frameLength)
        assertEquals(36, h.xingOffset)
    }

    @Test
    fun `mono header has smaller xing offset`() {
        val h = MpegFrameHeader.parse(TestAudio.header(9, mono = true), 0)!!
        assertEquals(1, h.channels)
        assertEquals(21, h.xingOffset)
    }

    @Test
    fun `parses MPEG2 layer III header`() {
        // 0xFF 0xF3: MPEG-2 Layer III; Bitrate-Index 8 = 64 kbit/s; Sample-Index 0 = 22050 Hz
        val h = MpegFrameHeader.parse(byteArrayOf(0xFF.toByte(), 0xF3.toByte(), 0x80.toByte(), 0x44), 0)!!
        assertEquals(2, h.version)
        assertEquals(64, h.bitrateKbps)
        assertEquals(22050, h.sampleRate)
        assertEquals(576, h.samplesPerFrame)
        assertEquals(72 * 64000 / 22050, h.frameLength)
    }

    @Test
    fun `rejects invalid headers`() {
        assertNull(MpegFrameHeader.parse(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0xF0.toByte(), 0x44), 0)) // Bitrate 15
        assertNull(MpegFrameHeader.parse(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x0C, 0x44), 0)) // freie Bitrate / Samplerate 3
        assertNull(MpegFrameHeader.parse(byteArrayOf(0xFF.toByte(), 0xF9.toByte(), 0x90.toByte(), 0x44), 0)) // reservierter Layer
        assertNull(MpegFrameHeader.parse(byteArrayOf(0x00, 0xFB.toByte(), 0x90.toByte(), 0x44), 0))
        assertNull(MpegFrameHeader.parse(byteArrayOf(0xFF.toByte()), 0))
    }

    @Test
    fun `CBR duration is computed from audio size`() {
        val audio = TestAudio.audioStream(100) // 100 × 417 Bytes
        val p = Mp3AudioReader.read(ByteArraySource(audio), 0)!!
        assertEquals(0L, p.audioStart)
        assertEquals(audio.size.toLong(), p.audioEnd)
        assertEquals(41700L * 8 / 128, p.durationMs)
        assertEquals(128, p.bitrateKbps)
        assertFalse(p.isVbr)
    }

    @Test
    fun `xing header gives exact VBR duration and average bitrate`() {
        val frames = 1000
        val bytes = 200_000
        val audio = TestAudio.xingFrame(frames, bytes) + TestAudio.audioStream(5)
        val p = Mp3AudioReader.read(ByteArraySource(audio), 0)!!
        val expectedMs = frames * 1152L * 1000 / 44100
        assertEquals(expectedMs, p.durationMs)
        assertEquals((bytes * 8L / expectedMs).toInt(), p.bitrateKbps)
        assertTrue(p.isVbr)
    }

    @Test
    fun `info header is treated as CBR`() {
        val audio = TestAudio.xingFrame(10, 4170, tag = "Info") + TestAudio.audioStream(9)
        val p = Mp3AudioReader.read(ByteArraySource(audio), 0)!!
        assertFalse(p.isVbr)
        assertEquals(10 * 1152L * 1000 / 44100, p.durationMs)
    }

    @Test
    fun `audio starts after id3v2 tag and ends before id3v1`() {
        val tag = TestAudio.tag(3, listOf(Frame("TIT2", textFrameData(0, "x"))), padding = 30)
        val audio = TestAudio.audioStream(10)
        val file = tag + audio + TestAudio.id3v1("v1")
        val p = Mp3AudioReader.read(ByteArraySource(file), tag.size.toLong())!!
        assertEquals(tag.size.toLong(), p.audioStart)
        assertEquals((tag.size + audio.size).toLong(), p.audioEnd)
    }

    @Test
    fun `junk and false sync bytes before first frame are skipped`() {
        // falsches Sync-Muster, dem kein gültiger zweiter Frame folgt
        val junk = byteArrayOf(0, 0, 0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x44, 1, 2, 3) + ByteArray(50)
        val file = junk + TestAudio.audioStream(4)
        val (offset, _) = Mp3AudioReader.findFirstFrame(file)!!
        assertEquals(junk.size, offset)
    }

    @Test
    fun `no audio returns null`() {
        assertNull(Mp3AudioReader.read(ByteArraySource(ByteArray(2000) { 7 }), 0))
        assertNull(Mp3AudioReader.read(ByteArraySource(ByteArray(0)), 0))
    }

    @Test
    fun `single frame file is accepted`() {
        assertNotNull(Mp3AudioReader.read(ByteArraySource(TestAudio.mpegFrame()), 0))
    }
}
