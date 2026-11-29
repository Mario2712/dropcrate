package io.github.mario2712.dropcrate.data.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestSplitTest {
    private val s = MultiValueSplitter(MultiValueSplitter.DEFAULT_SEPARATORS, listOf("AC/DC", "Simon & Garfunkel"))

    @Test
    fun `feat introduces guests`() {
        assertEquals(ArtistSplit(listOf("Metallica"), listOf("Marianne Faithfull")), s.splitArtists(listOf("Metallica feat. Marianne Faithfull")))
        assertEquals(ArtistSplit(listOf("A"), listOf("B", "C")), s.splitArtists(listOf("A ft. B & C")))
    }

    @Test
    fun `parentheses around feat are removed`() {
        assertEquals(ArtistSplit(listOf("Eminem"), listOf("Rihanna")), s.splitArtists(listOf("Eminem (feat. Rihanna)")))
        assertEquals(ArtistSplit(listOf("A"), listOf("B")), s.splitArtists(listOf("A [ft. B]")))
    }

    @Test
    fun `semicolon artists stay equal main artists`() {
        assertEquals(ArtistSplit(listOf("Metallica", "Marianne Faithfull"), emptyList()), s.splitArtists(listOf("Metallica; Marianne Faithfull")))
    }

    @Test
    fun `main artist never counts as guest and exceptions are kept`() {
        assertEquals(ArtistSplit(listOf("A", "B"), emptyList()), s.splitArtists(listOf("A; B", "A feat. B")))
        assertEquals(ArtistSplit(listOf("AC/DC"), listOf("Simon & Garfunkel")), s.splitArtists(listOf("AC/DC feat. Simon & Garfunkel")))
    }

    @Test
    fun `words containing ft are not markers and feat without separator config is ignored`() {
        assertEquals(ArtistSplit(listOf("Daft Punk"), emptyList()), s.splitArtists(listOf("Daft Punk")))
        val noFeat = MultiValueSplitter(listOf(";"))
        assertEquals(ArtistSplit(listOf("A feat. B"), emptyList()), noFeat.splitArtists(listOf("A feat. B")))
    }

    @Test
    fun `display`() {
        assertEquals("Metallica feat. Marianne Faithfull", MultiValueSplitter.displayArtists(ArtistSplit(listOf("Metallica"), listOf("Marianne Faithfull"))))
        assertEquals("A & B feat. C & D", MultiValueSplitter.displayArtists(ArtistSplit(listOf("A", "B"), listOf("C", "D"))))
        assertEquals("A, B & C", MultiValueSplitter.displayArtists(ArtistSplit(listOf("A", "B", "C"), emptyList())))
        assertEquals("Metallica & San Francisco Symphony Orchestra", MultiValueSplitter.displayNames("Metallica; San Francisco Symphony Orchestra"))
        assertEquals("Metallica", MultiValueSplitter.displayNames("Metallica"))
        assertNull(MultiValueSplitter.displayNames(""))
        assertEquals("Pendulum feat. Fats & TC", MultiValueSplitter.displayArtists(s.splitArtists(listOf("Pendulum feat. Fats | TC"))))
        assertEquals("A feat. B, C & D", MultiValueSplitter.displayArtists(ArtistSplit(listOf("A"), listOf("B", "C", "D"))))
        assertEquals("A", MultiValueSplitter.displayArtists(ArtistSplit(listOf("A"), emptyList())))
        assertNull(MultiValueSplitter.displayArtists(ArtistSplit(emptyList(), emptyList())))
    }
}
