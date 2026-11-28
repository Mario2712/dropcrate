package io.github.mario2712.dropcrate.data.tags

import org.junit.Assert.assertEquals
import org.junit.Test

class MultiValueSplitterTest {

    private val default = MultiValueSplitter()

    @Test
    fun `splits on all default symbol separators`() {
        assertEquals(listOf("A", "B", "C", "D", "E", "F"), default.split("A, B; C / D | E & F"))
    }

    @Test
    fun `splits without surrounding spaces`() {
        assertEquals(listOf("Rock", "Pop", "Metal"), default.split("Rock;Pop/Metal"))
    }

    @Test
    fun `word separators need word boundaries`() {
        assertEquals(listOf("Artist", "Guest"), default.split("Artist ft. Guest"))
        assertEquals(listOf("Artist", "Guest"), default.split("Artist feat. Guest"))
        assertEquals(listOf("Artist", "Guest"), default.split("Artist FEAT. Guest"))
        assertEquals(listOf("Minecraft. Remix"), default.split("Minecraft. Remix"))
        assertEquals(listOf("Theft. Inc"), default.split("Theft. Inc"))
    }

    @Test
    fun `trailing separator and blanks are ignored`() {
        assertEquals(listOf("Marvel Cinematic Universe", "Film Score"), default.split("Marvel Cinematic Universe; Film Score;"))
        assertEquals(emptyList<String>(), default.split(" ; ; "))
        assertEquals(emptyList<String>(), default.split(""))
    }

    @Test
    fun `duplicates are removed case insensitively keeping first spelling`() {
        assertEquals(listOf("Rock", "Pop"), default.split(listOf("Rock; Pop", "rock", "POP")))
    }

    @Test
    fun `native multi values and separators are combined`() {
        assertEquals(listOf("Indie Folk", "Alternative Folk", "Folk"), default.split(listOf("Indie Folk; Alternative Folk", "Folk")))
    }

    @Test
    fun `exceptions are never split`() {
        val s = MultiValueSplitter(exceptions = listOf("AC/DC", "Simon & Garfunkel", "Earth, Wind & Fire"))
        assertEquals(listOf("AC/DC"), s.split("AC/DC"))
        assertEquals(listOf("Simon & Garfunkel", "AC/DC"), s.split("Simon & Garfunkel; AC/DC"))
        assertEquals(listOf("Earth, Wind & Fire", "Chicago"), s.split("Earth, Wind & Fire & Chicago"))
    }

    @Test
    fun `exceptions match case insensitively and keep original spelling`() {
        val s = MultiValueSplitter(exceptions = listOf("AC/DC"))
        assertEquals(listOf("ac/dc", "Queen"), s.split("ac/dc; Queen"))
    }

    @Test
    fun `exceptions only match whole names`() {
        val s = MultiValueSplitter(exceptions = listOf("Muse"))
        assertEquals(listOf("Museum", "Band"), s.split("Museum & Band"))
    }

    @Test
    fun `longer exceptions take precedence over shorter ones`() {
        val s = MultiValueSplitter(exceptions = listOf("Earth", "Earth, Wind & Fire"))
        assertEquals(listOf("Earth, Wind & Fire"), s.split("Earth, Wind & Fire"))
    }

    @Test
    fun `custom separators`() {
        val s = MultiValueSplitter(separators = listOf(";"))
        assertEquals(listOf("A/B", "C & D"), s.split("A/B; C & D"))
    }

    @Test
    fun `no separators keeps value intact`() {
        val s = MultiValueSplitter(separators = emptyList())
        assertEquals(listOf("A; B"), s.split("A; B"))
    }

    @Test
    fun `regex special characters in separators are escaped`() {
        val s = MultiValueSplitter(separators = listOf("|", ".", "+"))
        assertEquals(listOf("A", "B", "C", "D"), s.split("A|B.C+D"))
    }

    @Test
    fun `real world examples from library`() {
        assertEquals(listOf("Daron Malakian and Scars on Broadway"), default.split("Daron Malakian and Scars on Broadway"))
        assertEquals(listOf("Alan Silvestri"), default.split("Alan Silvestri"))
        assertEquals(listOf("Indie Folk", "Alternative Folk"), default.split("Indie Folk; Alternative Folk"))
    }
}
