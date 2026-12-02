package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.tags.MultiValueSplitter
import io.github.mario2712.dropcrate.data.tags.TagField
import io.github.mario2712.dropcrate.data.tags.TrackTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagEditModelTest {

    private val splitter = MultiValueSplitter(exceptions = listOf("AC/DC"))

    @Test
    fun `single song values`() {
        val v = TagEditModel.combine(listOf(TrackTags(title = "T", artists = listOf("A", "B"), trackNo = 3, year = 2021)))
        assertEquals(FieldValue("T"), v[TagField.TITLE])
        assertEquals(FieldValue("A; B"), v[TagField.ARTIST])
        assertEquals(FieldValue("3"), v[TagField.TRACK])
        assertEquals(FieldValue("2021"), v[TagField.YEAR])
        assertEquals(FieldValue(""), v[TagField.COMMENT])
    }

    @Test
    fun `batch values are mixed when different`() {
        val v = TagEditModel.combine(
            listOf(TrackTags(title = "One", album = "Same", trackNo = 1), TrackTags(title = "Two", album = "Same", trackNo = 2)),
        )
        assertTrue(v.getValue(TagField.TITLE).mixed)
        assertTrue(v.getValue(TagField.TRACK).mixed)
        assertEquals(FieldValue("Same"), v[TagField.ALBUM])
    }

    @Test
    fun `normalize multi values with exceptions`() {
        assertEquals("AC/DC; Queen", TagEditModel.normalize(TagField.ARTIST, "AC/DC & Queen", splitter))
        assertEquals("Indie Folk; Alternative Folk", TagEditModel.normalize(TagField.GENRE, "Indie Folk;Alternative Folk;", splitter))
        assertEquals("Flowers for Vases / Descansos", TagEditModel.normalize(TagField.ALBUM, " Flowers for Vases / Descansos ", splitter))
        assertEquals("7", TagEditModel.normalize(TagField.TRACK, " 07 ", splitter))
        assertEquals("", TagEditModel.normalize(TagField.YEAR, "abc", splitter))
        assertEquals("  keep\n", TagEditModel.normalize(TagField.LYRICS, "  keep\n", splitter))
    }

    @Test
    fun `artist keeps feat for guests`() {
        assertEquals("B.o.B feat. Hayley Williams", TagEditModel.normalize(TagField.ARTIST, "B.o.B feat. Hayley Williams", splitter))
        assertEquals("Pendulum feat. Fats; TC", TagEditModel.normalize(TagField.ARTIST, "Pendulum feat. Fats | TC", splitter))
        assertEquals("A; B feat. C", TagEditModel.normalize(TagField.ARTIST, "A & B ft. C", splitter))
        // Album-Künstler bleibt ein reines Mehrfachfeld
        assertEquals("A; B", TagEditModel.normalize(TagField.ALBUM_ARTIST, "A feat. B", splitter))
    }

    @Test
    fun `changes contain only really changed fields`() {
        val original = TagEditModel.combine(listOf(TrackTags(title = "T", artists = listOf("A; B"), genres = listOf("Rock"))))
        val changes = TagEditModel.changes(
            original,
            mapOf(TagField.TITLE to "T ", TagField.ARTIST to "A/B", TagField.GENRE to "Pop"),
            splitter,
        )
        assertEquals(mapOf(TagField.GENRE to "Pop"), changes)
    }

    @Test
    fun `editing a mixed field is always a change`() {
        val original = TagEditModel.combine(listOf(TrackTags(album = "X"), TrackTags(album = "Y")))
        assertEquals(mapOf(TagField.ALBUM to "Z"), TagEditModel.changes(original, mapOf(TagField.ALBUM to "Z"), splitter))
        assertEquals(mapOf(TagField.ALBUM to ""), TagEditModel.changes(original, mapOf(TagField.ALBUM to ""), splitter))
    }

    @Test
    fun `move genre to collection`() {
        val (g, c) = TagEditModel.moveGenreToCollection(listOf("Marvel Cinematic Universe", "Film Score"), emptyList(), "Marvel Cinematic Universe")
        assertEquals("Film Score", g)
        assertEquals("Marvel Cinematic Universe", c)
        val (g2, c2) = TagEditModel.moveGenreToCollection(listOf("marvel cinematic universe"), listOf("Marvel Cinematic Universe"), "Marvel Cinematic Universe")
        assertEquals("", g2)
        assertEquals("Marvel Cinematic Universe", c2)
    }

    @Test
    fun `cover math`() {
        assertEquals(CoverMath.Rect(100, 0, 600), CoverMath.centerSquare(800, 600))
        assertEquals(CoverMath.Rect(0, 50, 500), CoverMath.centerSquare(500, 600))
        assertEquals(800, CoverMath.targetSize(3000, 800))
        assertEquals(500, CoverMath.targetSize(500, 800))
        assertEquals(2, CoverMath.sampleSize(3000, 2000, 800))
        assertEquals(1, CoverMath.sampleSize(1200, 1200, 800))
        assertFalse(CoverMath.sampleSize(5000, 5000, 800) < 4)
    }
}
