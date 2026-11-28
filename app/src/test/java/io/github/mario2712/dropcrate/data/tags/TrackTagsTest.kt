package io.github.mario2712.dropcrate.data.tags

import io.github.mario2712.dropcrate.data.tags.TestAudio.Frame
import io.github.mario2712.dropcrate.data.tags.TestAudio.apicData
import io.github.mario2712.dropcrate.data.tags.TestAudio.langTextData
import io.github.mario2712.dropcrate.data.tags.TestAudio.tag
import io.github.mario2712.dropcrate.data.tags.TestAudio.textFrameData
import io.github.mario2712.dropcrate.data.tags.TestAudio.txxxData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackTagsTest {

    private fun tagsOf(version: Int, vararg frames: Frame, v1: Id3v1Tag? = null) =
        TrackTags.from(Id3v2Reader.parse(tag(version, frames.toList())), v1)

    @Test
    fun `maps all supported fields`() {
        val t = tagsOf(
            4,
            Frame("TIT2", textFrameData(3, "My Limb")),
            Frame("TPE1", textFrameData(3, "Hayley Williams")),
            Frame("TPE2", textFrameData(3, "Hayley Williams")),
            Frame("TALB", textFrameData(3, "Flowers for Vases / Descansos")),
            Frame("TCOM", textFrameData(3, "Hayley Williams")),
            Frame("TEXT", textFrameData(3, "Hayley Williams")),
            Frame("TCON", textFrameData(3, "Indie Folk; Alternative Folk")),
            Frame("TIT1", textFrameData(3, "Marvel Cinematic Universe")),
            Frame("TDRC", textFrameData(3, "2021-02-05")),
            Frame("TRCK", textFrameData(3, "2/15")),
            Frame("TPOS", textFrameData(3, "1/1")),
            Frame("COMM", langTextData("Kommentar")),
            Frame("USLT", langTextData("Text")),
            Frame("TXXX", txxxData("DROPCRATE_ID", "uuid-1")),
            Frame("TSOP", textFrameData(3, "Williams, Hayley")),
            Frame("TLEN", textFrameData(3, "215000")),
        )
        assertEquals("My Limb", t.title)
        assertEquals(listOf("Hayley Williams"), t.artists)
        assertEquals(listOf("Hayley Williams"), t.albumArtists)
        assertEquals("Flowers for Vases / Descansos", t.album)
        assertEquals(listOf("Hayley Williams"), t.composers)
        assertEquals(listOf("Hayley Williams"), t.lyricists)
        assertEquals(listOf("Indie Folk; Alternative Folk"), t.genres)
        assertEquals(listOf("Marvel Cinematic Universe"), t.groupings)
        assertEquals(2021, t.year)
        assertEquals(2, t.trackNo)
        assertEquals(15, t.trackTotal)
        assertEquals(1, t.discNo)
        assertEquals(1, t.discTotal)
        assertEquals("Kommentar", t.comment)
        assertEquals("Text", t.lyrics)
        assertEquals("uuid-1", t.dropcrateId)
        assertEquals("Williams, Hayley", t.sortArtist)
        assertEquals(215000L, t.lengthMs)
    }

    @Test
    fun `v23 year from TYER`() {
        assertEquals(2012, tagsOf(3, Frame("TYER", textFrameData(0, "2012"))).year)
    }

    @Test
    fun `TDRC wins over TYER and original year is fallback`() {
        assertEquals(2010, tagsOf(4, Frame("TDRC", textFrameData(3, "2010")), Frame("TYER", textFrameData(3, "1999"))).year)
        assertEquals(1975, tagsOf(4, Frame("TDOR", textFrameData(3, "1975"))).year)
    }

    @Test
    fun `numeric genre references are resolved`() {
        assertEquals(listOf("Rock"), tagsOf(3, Frame("TCON", textFrameData(0, "(17)"))).genres)
        assertEquals(listOf("Soundtrack", "Film Score"), tagsOf(4, Frame("TCON", textFrameData(3, "24", "Film Score"))).genres)
    }

    @Test
    fun `empty and blank values are ignored`() {
        val t = tagsOf(4, Frame("TPE1", textFrameData(3, " ", "A")), Frame("TIT2", textFrameData(3, "   ")))
        assertEquals(listOf("A"), t.artists)
        assertNull(t.title)
    }

    @Test
    fun `iTunes internal comments are ignored`() {
        val t = tagsOf(
            3,
            Frame("COMM", langTextData(" 00000A2B 0000", description = "iTunNORM")),
            Frame("COMM", langTextData("Echter Kommentar")),
        )
        assertEquals("Echter Kommentar", t.comment)
    }

    @Test
    fun `front cover is preferred over other pictures`() {
        val back = byteArrayOf(1)
        val front = byteArrayOf(2, 2)
        val t = tagsOf(3, Frame("APIC", apicData(back, type = 4)), Frame("APIC", apicData(front, type = 3)))
        assertArrayEquals(front, t.cover!!.data)
        val onlyOther = tagsOf(3, Frame("APIC", apicData(back, type = 0)))
        assertArrayEquals(back, onlyOther.cover!!.data)
    }

    @Test
    fun `id3v1 fills only missing fields`() {
        val v1 = Id3v1Tag("V1 Title", "V1 Artist", "V1 Album", 1999, "v1 comment", 7, "Rock")
        val t = tagsOf(3, Frame("TIT2", textFrameData(0, "V2 Title")), v1 = v1)
        assertEquals("V2 Title", t.title)
        assertEquals(listOf("V1 Artist"), t.artists)
        assertEquals("V1 Album", t.album)
        assertEquals(1999, t.year)
        assertEquals(7, t.trackNo)
        assertEquals(listOf("Rock"), t.genres)
        assertEquals("v1 comment", t.comment)
    }

    @Test
    fun `no tags at all yields empty TrackTags`() {
        assertEquals(TrackTags(), TrackTags.from(null, null))
    }

    @Test
    fun `parseNumberPair handles variants`() {
        assertEquals(3 to 12, TrackTags.parseNumberPair("3/12"))
        assertEquals(7 to null, TrackTags.parseNumberPair("07"))
        assertEquals(7 to 9, TrackTags.parseNumberPair(" 7 / 9 "))
        assertEquals(null to null, TrackTags.parseNumberPair("abc"))
        assertEquals(null to null, TrackTags.parseNumberPair("0"))
        assertEquals(null to null, TrackTags.parseNumberPair(null))
    }

    @Test
    fun `parseYear handles dates and garbage`() {
        assertEquals(2012, TrackTags.parseYear("2012"))
        assertEquals(2012, TrackTags.parseYear("2012-05-04T10:00"))
        assertNull(TrackTags.parseYear("12"))
        assertNull(TrackTags.parseYear("unknown"))
        assertNull(TrackTags.parseYear(""))
    }
}
