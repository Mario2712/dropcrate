package io.github.mario2712.dropcrate.data.tags

import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.langTextData
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import io.github.mario2712.dropcrate.data.tags.TestAudio.txxxData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Mp3TagWriterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val audio = TestAudio.audioStream(60, seed = 9)

    private fun mp3(tag: ByteArray = ByteArray(0), v1: ByteArray = ByteArray(0)): File =
        tmp.newFile("song-${System.nanoTime()}.mp3").apply { writeBytes(tag + audio + v1) }

    private fun analyze(f: File) = FileByteSource(f).use { Mp3Analyzer.analyze(it) }
    private fun readTag(f: File) = FileByteSource(f).use { Id3v2Reader.read(it)!! }

    private val v23 = TestAudio.tag(
        3,
        listOf(
            Frame("TIT2", textFrameData(1, "Old Title")),
            Frame("TPE1", textFrameData(0, "Artist")),
            Frame("TALB", textFrameData(0, "Album")),
            Frame("TYER", textFrameData(0, "2005")),
            Frame("TRCK", textFrameData(0, "3/12")),
            Frame("TCON", textFrameData(0, "(17)")),
            Frame("COMM", langTextData("iTunes stuff", description = "iTunNORM")),
            Frame("COMM", langTextData("Kommentar")),
            Frame("PRIV", byteArrayOf(1, 2, 3, 4)),
            Frame("APIC", apicData(byteArrayOf(9, 9, 9))),
        ),
        padding = 100,
    )

    @Test
    fun `writes v24 tag, keeps audio and unknown frames`() {
        val f = mp3(v23)
        val before = analyze(f)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "Neuer Titel – ü")))
        val after = analyze(f)
        assertEquals(4, after.id3v2Version)
        assertEquals("Neuer Titel – ü", after.tags.title)
        assertEquals(listOf("Artist"), after.tags.artists)
        assertEquals("Album", after.tags.album)
        assertEquals(before.audioFingerprint, after.audioFingerprint)
        assertEquals(2005, after.tags.year) // TYER → TDRC übernommen
        assertEquals(3, after.tags.trackNo)
        assertEquals(12, after.tags.trackTotal)
        assertEquals(listOf("Rock"), after.tags.genres)
        val tag = readTag(f)
        assertTrue(tag.frames.any { it is Id3Frame.Unknown && it.id == "PRIV" })
        assertTrue(tag.frames.none { it.id == "TYER" })
        assertArrayEquals(byteArrayOf(9, 9, 9), after.tags.cover!!.data)
    }

    @Test
    fun `audio bytes are copied exactly`() {
        val f = mp3(v23, TestAudio.id3v1("v1"))
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.ALBUM to "X")))
        val bytes = f.readBytes()
        val tagSize = Id3v2Reader.totalTagSize(bytes)!!
        assertArrayEquals(audio, bytes.copyOfRange(tagSize, bytes.size))
    }

    @Test
    fun `id3v1 is removed so cleared fields do not come back`() {
        val f = mp3(TestAudio.tag(3, listOf(Frame("TALB", textFrameData(0, "Album")))), TestAudio.id3v1(album = "Album"))
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.ALBUM to "")))
        val after = analyze(f)
        assertNull(after.tags.album)
        assertNull(FileByteSource(f).use { Id3v1Reader.read(it) })
    }

    @Test
    fun `empty value removes field`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.ARTIST to "  ")))
        assertTrue(analyze(f).tags.artists.isEmpty())
    }

    @Test
    fun `compilation flag is written and removed`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.ALBUM_ARTIST to "Various Artists", TagField.COMPILATION to "1")))
        val t = analyze(f).tags
        assertTrue(t.compilation)
        assertEquals(listOf("Various Artists"), t.albumArtists)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.COMPILATION to "")))
        assertTrue(!analyze(f).tags.compilation)
    }

    @Test
    fun `multi value and unicode fields`() {
        val f = mp3(v23)
        Mp3TagWriter.write(
            f,
            TagChanges(
                mapOf(
                    TagField.GENRE to "Indie Folk; Alternative Folk",
                    TagField.GROUPING to "Marvel Cinematic Universe",
                    TagField.COMPOSER to "Ramin Djawadi",
                    TagField.LYRICIST to "日本語",
                    TagField.ALBUM_ARTIST to "Alan Silvestri",
                ),
            ),
        )
        val t = analyze(f).tags
        assertEquals(listOf("Indie Folk; Alternative Folk"), t.genres)
        assertEquals(listOf("Marvel Cinematic Universe"), t.groupings)
        assertEquals(listOf("Ramin Djawadi"), t.composers)
        assertEquals(listOf("日本語"), t.lyricists)
        assertEquals(listOf("Alan Silvestri"), t.albumArtists)
    }

    @Test
    fun `track and disc numbers combine with existing totals`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TRACK to "5")))
        assertEquals(5, analyze(f).tags.trackNo)
        assertEquals(12, analyze(f).tags.trackTotal)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TRACK_TOTAL to "")))
        assertEquals(5, analyze(f).tags.trackNo)
        assertNull(analyze(f).tags.trackTotal)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.DISC to "1", TagField.DISC_TOTAL to "2")))
        assertEquals(1, analyze(f).tags.discNo)
        assertEquals(2, analyze(f).tags.discTotal)
    }

    @Test
    fun `year comment and lyrics`() {
        val f = mp3(v23)
        Mp3TagWriter.write(
            f,
            TagChanges(mapOf(TagField.YEAR to "2012", TagField.COMMENT to "Neu", TagField.LYRICS to "Zeile 1\nZeile 2\n")),
        )
        val t = analyze(f).tags
        assertEquals(2012, t.year)
        assertEquals("Neu", t.comment)
        assertEquals("Zeile 1\nZeile 2", t.lyrics)
        // iTunes-interner Kommentar bleibt erhalten
        assertTrue(readTag(f).frames.any { it is Id3Frame.LanguageText && it.description == "iTunNORM" })
    }

    @Test
    fun `cover can be replaced and removed`() {
        val f = mp3(v23)
        val newCover = ByteArray(5000) { (it % 251).toByte() }
        Mp3TagWriter.write(f, TagChanges(cover = CoverChange.Set(newCover)))
        val t = analyze(f).tags
        assertArrayEquals(newCover, t.cover!!.data)
        assertEquals(3, t.cover!!.pictureType)
        assertEquals(1, readTag(f).frames.count { it is Id3Frame.Picture })
        Mp3TagWriter.write(f, TagChanges(cover = CoverChange.Remove))
        assertNull(analyze(f).tags.cover)
    }

    @Test
    fun `dropcrate id is added once and never replaced`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(dropcrateId = "id-1"))
        assertEquals("id-1", analyze(f).tags.dropcrateId)
        Mp3TagWriter.write(f, TagChanges(dropcrateId = "id-2"))
        assertEquals("id-1", analyze(f).tags.dropcrateId)
    }

    @Test
    fun `existing dropcrate id from other tagger is kept`() {
        val f = mp3(TestAudio.tag(4, listOf(Frame("TXXX", txxxData("DROPCRATE_ID", "keep")))))
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "T"), dropcrateId = "other"))
        assertEquals("keep", analyze(f).tags.dropcrateId)
    }

    @Test
    fun `file without any tag gets one`() {
        val f = mp3()
        val fp = analyze(f).audioFingerprint
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "Neu", TagField.ARTIST to "A")))
        val a = analyze(f)
        assertEquals("Neu", a.tags.title)
        assertEquals(fp, a.audioFingerprint)
    }

    @Test
    fun `writing twice is stable and file size stays sane`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "A")))
        val size1 = f.length()
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "A")))
        assertEquals(size1, f.length())
    }

    @Test
    fun `no temp file is left behind`() {
        val f = mp3(v23)
        Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "A")))
        assertFalse(f.parentFile!!.listFiles()!!.any { it.name.endsWith(".dropcrate-tmp") })
    }

    @Test
    fun `missing file fails without side effects`() {
        try {
            Mp3TagWriter.write(File(tmp.root, "nope.mp3"), TagChanges(mapOf(TagField.TITLE to "A")))
            fail("Exception erwartet")
        } catch (e: TagWriteException) {
            assertTrue(e.message!!.contains("nicht gefunden"))
        }
    }

    @Test
    fun `read only directory keeps original untouched`() {
        val dir = tmp.newFolder("ro")
        val f = File(dir, "s.mp3").apply { writeBytes(v23 + audio) }
        val original = f.readBytes()
        dir.setWritable(false)
        try {
            Mp3TagWriter.write(f, TagChanges(mapOf(TagField.TITLE to "A")))
            // Läuft der Test als root, ist der Ordner trotzdem beschreibbar – dann muss das Schreiben korrekt sein.
            assertEquals("A", analyze(f).tags.title)
        } catch (e: TagWriteException) {
            assertArrayEquals(original, f.readBytes())
        } finally {
            dir.setWritable(true)
        }
    }

    @Test
    fun `writer encodes frames that the reader understands`() {
        val frames = listOf(
            Id3Frame.Text("TIT2", listOf("A", "B")),
            Id3Frame.UserText("X", listOf("v")),
            Id3Frame.LanguageText("USLT", "de", "", "Text"),
            Id3Frame.Picture("image/png", 3, "d", byteArrayOf(1, 2)),
            Id3Frame.Unknown("PRIV", byteArrayOf(5)),
            Id3Frame.Unknown("PIC", byteArrayOf(5)), // v2.2-ID → nicht schreibbar
            Id3Frame.Text("TYER", listOf("2000")), // in v2.4 obsolet
        )
        val tag = Id3v2Reader.parse(Id3v2Writer.buildTag(frames, padding = 10))!!
        assertEquals(listOf("A", "B"), tag.text("TIT2"))
        assertEquals(listOf("v"), tag.userText("X"))
        assertEquals("de ", tag.frames.filterIsInstance<Id3Frame.LanguageText>().single().language)
        assertEquals("image/png", tag.frames.filterIsInstance<Id3Frame.Picture>().single().mimeType)
        assertEquals(listOf("TIT2", "TXXX", "USLT", "APIC", "PRIV"), tag.frames.map { it.id })
    }
}
