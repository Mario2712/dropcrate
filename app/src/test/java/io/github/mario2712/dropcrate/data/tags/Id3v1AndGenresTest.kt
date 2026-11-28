package io.github.mario2712.dropcrate.data.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Id3v1AndGenresTest {

    @Test
    fun `reads id3v1_1 with track number`() {
        val t = Id3v1Reader.parse(TestAudio.id3v1("Title", "Artist", "Album", "2003", "Comment", track = 5, genre = 17))!!
        assertEquals("Title", t.title)
        assertEquals("Artist", t.artist)
        assertEquals("Album", t.album)
        assertEquals(2003, t.year)
        assertEquals("Comment", t.comment)
        assertEquals(5, t.track)
        assertEquals("Rock", t.genre)
    }

    @Test
    fun `reads id3v1_0 without track and with unknown genre`() {
        val t = Id3v1Reader.parse(TestAudio.id3v1("T", year = "abcd", comment = "x".repeat(30)))!!
        assertNull(t.track)
        assertNull(t.year)
        assertNull(t.genre)
        assertNull(t.artist)
        assertEquals(30, t.comment!!.length)
    }

    @Test
    fun `non TAG data is not an id3v1 tag`() {
        assertNull(Id3v1Reader.parse(ByteArray(128)))
        assertNull(Id3v1Reader.parse(ByteArray(10)))
    }

    @Test
    fun `read from source uses last 128 bytes`() {
        val file = TestAudio.audioStream(2) + TestAudio.id3v1("End")
        assertEquals("End", Id3v1Reader.read(ByteArraySource(file))!!.title)
        assertNull(Id3v1Reader.read(ByteArraySource(ByteArray(50))))
    }

    @Test
    fun `genre references`() {
        assertEquals("Blues", Id3Genres.resolve("(0)"))
        assertEquals("Soundtrack", Id3Genres.resolve("24"))
        assertEquals("Film Score", Id3Genres.resolve("(24)Film Score"))
        assertEquals("Remix", Id3Genres.resolve("(RX)"))
        assertEquals("Cover", Id3Genres.resolve("(CR)"))
        assertEquals("(999)", Id3Genres.resolve("(999)"))
        assertEquals("Acoustic Folk Punk", Id3Genres.resolve("Acoustic Folk Punk"))
        assertEquals("1985", Id3Genres.resolve("1985"))
        assertEquals("Psybient", Id3Genres.byIndex(191))
        assertNull(Id3Genres.byIndex(192))
    }

    @Test
    fun `ape tag before id3v1 is detected`() {
        val apeBody = ByteArray(40) { 1 }
        val footer = ByteArray(32)
        TestAudio.latin1("APETAGEX").copyInto(footer, 0)
        val size = apeBody.size + 32
        footer[12] = size.toByte(); footer[13] = (size shr 8).toByte()
        val file = TestAudio.audioStream(2) + apeBody + footer + TestAudio.id3v1("x")
        val src = ByteArraySource(file)
        assertEquals(size.toLong(), ApeTagLocator.sizeBefore(src, file.size - 128L))
        assertEquals(0L, ApeTagLocator.sizeBefore(src, file.size.toLong()))
    }
}
