package io.github.mario2712.dropcrate.data.tags

import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.deflate
import io.github.mario2712.dropcrate.data.tags.TestAudio.frameBytesV22
import io.github.mario2712.dropcrate.data.tags.TestAudio.int32
import io.github.mario2712.dropcrate.data.tags.TestAudio.langTextData
import io.github.mario2712.dropcrate.data.tags.TestAudio.latin1
import io.github.mario2712.dropcrate.data.tags.TestAudio.synchsafe
import io.github.mario2712.dropcrate.data.tags.TestAudio.tag
import io.github.mario2712.dropcrate.data.tags.TestAudio.tagFromBody
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import io.github.mario2712.dropcrate.data.tags.TestAudio.txxxData
import io.github.mario2712.dropcrate.data.tags.TestAudio.unsynchronise
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3v2ReaderTest {

    private fun parse(bytes: ByteArray): Id3v2Tag = Id3v2Reader.parse(bytes)!!

    // ---------- Header ----------

    @Test
    fun `totalTagSize returns null for non ID3 data`() {
        assertNull(Id3v2Reader.totalTagSize(latin1("RIFF0000000000")))
        assertNull(Id3v2Reader.totalTagSize(ByteArray(5)))
    }

    @Test
    fun `totalTagSize rejects unsupported versions and invalid synchsafe sizes`() {
        assertNull(Id3v2Reader.totalTagSize(latin1("ID3") + byteArrayOf(5, 0, 0) + synchsafe(10)))
        assertNull(Id3v2Reader.totalTagSize(latin1("ID3") + byteArrayOf(3, 0, 0, 0x80.toByte(), 0, 0, 0)))
    }

    @Test
    fun `totalTagSize includes header and body`() {
        val bytes = tag(3, listOf(Frame("TIT2", textFrameData(0, "Hi"))), padding = 100)
        assertEquals(bytes.size, Id3v2Reader.totalTagSize(bytes))
    }

    @Test
    fun `totalTagSize includes v24 footer`() {
        val bytes = tag(4, listOf(Frame("TIT2", textFrameData(3, "Hi"))), flags = 0x10, footer = true)
        assertEquals(bytes.size, Id3v2Reader.totalTagSize(bytes))
        assertEquals("Hi", parse(bytes).firstText("TIT2"))
    }

    // ---------- Text-Encodings ----------

    @Test
    fun `reads latin1 text frames in v23`() {
        val t = parse(tag(3, listOf(Frame("TIT2", textFrameData(0, "Café Müller")))))
        assertEquals(3, t.majorVersion)
        assertEquals("Café Müller", t.firstText("TIT2"))
    }

    @Test
    fun `reads utf16 with BOM`() {
        val t = parse(tag(3, listOf(Frame("TPE1", textFrameData(1, "Ramin Djawadi – 日本")))))
        assertEquals("Ramin Djawadi – 日本", t.firstText("TPE1"))
    }

    @Test
    fun `reads utf16 big endian and utf8 in v24`() {
        val t = parse(
            tag(
                4,
                listOf(
                    Frame("TIT2", textFrameData(2, "Ärger")),
                    Frame("TALB", textFrameData(3, "Flowers for Vases / Descansos")),
                ),
            ),
        )
        assertEquals("Ärger", t.firstText("TIT2"))
        assertEquals("Flowers for Vases / Descansos", t.firstText("TALB"))
    }

    @Test
    fun `utf16 without BOM falls back to little endian`() {
        val data = byteArrayOf(1) + "Abc".toByteArray(Charsets.UTF_16LE)
        assertEquals("Abc", parse(tag(3, listOf(Frame("TIT2", data)))).firstText("TIT2"))
    }

    @Test
    fun `null separated multi values are split in all encodings`() {
        for (enc in 0..3) {
            val t = parse(tag(4, listOf(Frame("TCON", textFrameData(enc, "Indie Folk", "Alternative Folk")))))
            assertEquals("encoding $enc", listOf("Indie Folk", "Alternative Folk"), t.text("TCON"))
        }
    }

    @Test
    fun `trailing terminators do not create empty values`() {
        val data = textFrameData(3, "Rock") + byteArrayOf(0)
        assertEquals(listOf("Rock"), parse(tag(4, listOf(Frame("TCON", data)))).text("TCON"))
        val data16 = textFrameData(1, "Rock") + byteArrayOf(0, 0)
        assertEquals(listOf("Rock"), parse(tag(3, listOf(Frame("TCON", data16)))).text("TCON"))
    }

    // ---------- Spezielle Frames ----------

    @Test
    fun `reads TXXX user text`() {
        val t = parse(tag(4, listOf(Frame("TXXX", txxxData("DROPCRATE_ID", "abc-123")))))
        assertEquals(listOf("abc-123"), t.userText("dropcrate_id"))
    }

    @Test
    fun `reads COMM and USLT with language and description`() {
        val t = parse(
            tag(
                3,
                listOf(
                    Frame("COMM", langTextData("Ein Kommentar", description = "", language = "deu")),
                    Frame("USLT", langTextData("Line 1\nLine 2", encoding = 1)),
                ),
            ),
        )
        val comm = t.frames.filterIsInstance<Id3Frame.LanguageText>().first { it.id == "COMM" }
        assertEquals("deu", comm.language)
        assertEquals("Ein Kommentar", comm.text)
        val uslt = t.frames.filterIsInstance<Id3Frame.LanguageText>().first { it.id == "USLT" }
        assertEquals("Line 1\nLine 2", uslt.text)
    }

    @Test
    fun `reads APIC picture with binary data`() {
        val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 0, 0, 4)
        val t = parse(tag(3, listOf(Frame("APIC", apicData(image, type = 3, description = "Cover")))))
        val pic = t.frames.filterIsInstance<Id3Frame.Picture>().single()
        assertEquals("image/jpeg", pic.mimeType)
        assertEquals(3, pic.pictureType)
        assertEquals("Cover", pic.description)
        assertArrayEquals(image, pic.data)
    }

    @Test
    fun `unknown frames are preserved`() {
        val t = parse(tag(3, listOf(Frame("PRIV", byteArrayOf(1, 2, 3)))))
        val unknown = t.frames.single() as Id3Frame.Unknown
        assertEquals("PRIV", unknown.id)
        assertArrayEquals(byteArrayOf(1, 2, 3), unknown.data)
    }

    // ---------- Struktur ----------

    @Test
    fun `padding ends frame parsing`() {
        val t = parse(tag(3, listOf(Frame("TIT2", textFrameData(0, "A"))), padding = 512))
        assertEquals(1, t.frames.size)
    }

    @Test
    fun `invalid frame id stops parsing without crash`() {
        val body = TestAudio.frameBytes(3, Frame("TIT2", textFrameData(0, "A"))) + latin1("ab!d") + ByteArray(20)
        val t = parse(tagFromBody(3, body))
        assertEquals(listOf("A"), t.text("TIT2"))
    }

    @Test
    fun `frame with size beyond tag end is ignored`() {
        val body = latin1("TIT2") + int32(9999) + byteArrayOf(0, 0) + textFrameData(0, "X")
        val t = parse(tagFromBody(3, body))
        assertTrue(t.frames.isEmpty())
    }

    @Test
    fun `truncated tag bytes do not crash`() {
        val full = tag(3, listOf(Frame("TIT2", textFrameData(0, "Title")), Frame("TPE1", textFrameData(0, "Artist"))))
        val truncated = full.copyOf(full.size - 3)
        val t = Id3v2Reader.parse(truncated)
        assertNotNull(t)
        assertEquals("Title", t!!.firstText("TIT2"))
    }

    @Test
    fun `v23 extended header is skipped`() {
        val ext = int32(6) + byteArrayOf(0, 0) + int32(0)
        val t = parse(tag(3, listOf(Frame("TIT2", textFrameData(0, "Ext"))), flags = 0x40, extendedHeader = ext))
        assertEquals("Ext", t.firstText("TIT2"))
    }

    @Test
    fun `v24 extended header is skipped`() {
        val ext = synchsafe(6) + byteArrayOf(1, 0)
        val t = parse(tag(4, listOf(Frame("TIT2", textFrameData(3, "Ext4"))), flags = 0x40, extendedHeader = ext))
        assertEquals("Ext4", t.firstText("TIT2"))
    }

    // ---------- Unsynchronisation & Kompression ----------

    @Test
    fun `removeUnsynchronisation drops inserted zero bytes`() {
        val raw = byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x01, 0xFF.toByte(), 0x00, 0xFF.toByte())
        assertArrayEquals(raw, Id3v2Reader.removeUnsynchronisation(unsynchronise(raw)))
    }

    @Test
    fun `v23 whole tag unsynchronisation is reversed`() {
        val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0xFF.toByte(), 0x00, 9)
        val bytes = tag(
            3,
            listOf(Frame("TIT2", textFrameData(0, "Unsync")), Frame("APIC", apicData(image))),
            flags = 0x80,
            unsyncWholeBody = true,
        )
        val t = parse(bytes)
        assertEquals("Unsync", t.firstText("TIT2"))
        assertArrayEquals(image, t.frames.filterIsInstance<Id3Frame.Picture>().single().data)
    }

    @Test
    fun `v24 frame level unsynchronisation with data length indicator`() {
        val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xFB.toByte(), 7)
        val plain = apicData(image)
        val unsynced = unsynchronise(plain)
        val data = synchsafe(plain.size) + unsynced
        val t = parse(tag(4, listOf(Frame("APIC", data, flags = 0x0002 or 0x0001))))
        assertArrayEquals(image, t.frames.filterIsInstance<Id3Frame.Picture>().single().data)
    }

    @Test
    fun `v23 compressed frame is inflated`() {
        val plain = textFrameData(0, "Compressed Title")
        val data = int32(plain.size) + deflate(plain)
        val t = parse(tag(3, listOf(Frame("TIT2", data, flags = 0x0080))))
        assertEquals("Compressed Title", t.firstText("TIT2"))
    }

    @Test
    fun `v24 compressed frame with data length indicator is inflated`() {
        val plain = textFrameData(3, "Komprimiert")
        val data = synchsafe(plain.size) + deflate(plain)
        val t = parse(tag(4, listOf(Frame("TIT2", data, flags = 0x0008 or 0x0001))))
        assertEquals("Komprimiert", t.firstText("TIT2"))
    }

    @Test
    fun `encrypted frames are skipped`() {
        val t = parse(
            tag(3, listOf(Frame("TIT2", textFrameData(0, "Secret"), flags = 0x0040), Frame("TPE1", textFrameData(0, "Visible")))),
        )
        assertNull(t.firstText("TIT2"))
        assertEquals("Visible", t.firstText("TPE1"))
    }

    @Test
    fun `v24 tag with non synchsafe frame sizes (iTunes bug) is read`() {
        // Frame > 127 Bytes, Größe fälschlich als normaler 32-Bit-Wert geschrieben
        val longTitle = "x".repeat(200)
        val f1 = textFrameData(3, longTitle)
        val f2 = textFrameData(3, "Artist")
        val body = latin1("TIT2") + int32(f1.size) + byteArrayOf(0, 0) + f1 +
            latin1("TPE1") + int32(f2.size) + byteArrayOf(0, 0) + f2
        val t = parse(tagFromBody(4, body))
        assertEquals(longTitle, t.firstText("TIT2"))
        assertEquals("Artist", t.firstText("TPE1"))
    }

    // ---------- v2.2 ----------

    @Test
    fun `v22 frames are mapped to v23 ids`() {
        val pic = byteArrayOf(0) + latin1("PNG") + byteArrayOf(3) + byteArrayOf(0) + byteArrayOf(9, 8, 7)
        val body = frameBytesV22("TT2", textFrameData(0, "Old")) +
            frameBytesV22("TP1", textFrameData(0, "Artist")) +
            frameBytesV22("TCO", textFrameData(0, "(17)")) +
            frameBytesV22("PIC", pic)
        val t = parse(tagFromBody(2, body))
        assertEquals("Old", t.firstText("TIT2"))
        assertEquals("Artist", t.firstText("TPE1"))
        assertEquals("(17)", t.firstText("TCON"))
        val p = t.frames.filterIsInstance<Id3Frame.Picture>().single()
        assertEquals("image/png", p.mimeType)
        assertArrayEquals(byteArrayOf(9, 8, 7), p.data)
    }

    // ---------- Quelle ----------

    @Test
    fun `read from source only reads the tag`() {
        val tagBytes = tag(3, listOf(Frame("TIT2", textFrameData(0, "Src"))), padding = 50)
        val file = tagBytes + TestAudio.audioStream(3)
        val t = Id3v2Reader.read(ByteArraySource(file))!!
        assertEquals(tagBytes.size, t.totalSize)
        assertEquals("Src", t.firstText("TIT2"))
    }

    @Test
    fun `read returns null when file has no tag`() {
        assertNull(Id3v2Reader.read(ByteArraySource(TestAudio.audioStream(2))))
    }
}
