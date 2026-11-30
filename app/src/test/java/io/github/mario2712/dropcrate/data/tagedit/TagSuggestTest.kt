package io.github.mario2712.dropcrate.data.tagedit

import io.github.mario2712.dropcrate.data.tags.TagField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagSuggestTest {
    private val names = listOf("Brian Tyler", "Tyler Bates", "Bonnie Tyler", "Hans Zimmer", "Steven Tyler-Smith")

    @Test
    fun `matches anywhere and ranks word starts`() {
        assertEquals(listOf("Tyler Bates", "Brian Tyler", "Bonnie Tyler", "Steven Tyler-Smith"), TagSuggest.suggest("Tyler", names, multi = true))
        assertEquals(listOf("Hans Zimmer"), TagSuggest.suggest("imm", names, multi = true))
    }

    @Test
    fun `needs at least two characters`() {
        assertTrue(TagSuggest.suggest("T", names, multi = true).isEmpty())
        assertTrue(TagSuggest.suggest("", names, multi = true).isEmpty())
    }

    @Test
    fun `works for second and third entries and skips values already entered`() {
        assertEquals(listOf("Tyler Bates", "Bonnie Tyler", "Steven Tyler-Smith"), TagSuggest.suggest("Brian Tyler; tyl", names, multi = true))
        assertEquals(listOf("Hans Zimmer"), TagSuggest.suggest("Brian Tyler; Tyler Bates;zim", names, multi = true))
    }

    @Test
    fun `exact value hides suggestions`() {
        assertTrue(TagSuggest.suggest("Hans Zimmer", names, multi = true).isEmpty())
    }

    @Test
    fun `apply replaces only the current entry`() {
        assertEquals("Brian Tyler", TagSuggest.apply("Tyl", "Brian Tyler", multi = true))
        assertEquals("Brian Tyler; Tyler Bates", TagSuggest.apply("Brian Tyler; Tyl", "Tyler Bates", multi = true))
        assertEquals("Brian Tyler; Tyler Bates", TagSuggest.apply("Brian Tyler;tyl", "Tyler Bates", multi = true))
    }

    @Test
    fun `single value fields use the whole text`() {
        assertEquals(listOf("Nightmare; Live"), TagSuggest.suggest("Night", listOf("Nightmare; Live"), multi = false))
        assertEquals("Nightmare", TagSuggest.apply("Ni; x", "Nightmare", multi = false))
    }

    @Test
    fun `person candidates prefer the matching role`() {
        val c = TagSuggest.candidates(
            personsByRole = mapOf("ARTIST" to listOf("Metallica", "Brian Tyler"), "COMPOSER" to listOf("Ennio Morricone", "Brian Tyler")),
            genres = listOf("Rock", "Ambient"), collections = emptyList(), albums = listOf("B", "A", "A"),
        )
        assertEquals(listOf("Brian Tyler", "Ennio Morricone", "Metallica"), c[TagField.COMPOSER])
        assertEquals(listOf("Brian Tyler", "Metallica", "Ennio Morricone"), c[TagField.ARTIST])
        assertEquals(listOf("Ambient", "Rock"), c[TagField.GENRE])
        assertEquals(listOf("A", "B"), c[TagField.ALBUM])
    }
}
