package io.github.mario2712.dropcrate.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderComparatorTest {

    private fun sorted(vararg items: String) = items.sortedWith(NaturalOrderComparator)

    @Test
    fun `numbers are compared numerically`() {
        assertEquals(listOf("2", "10", "100"), sorted("100", "2", "10"))
    }

    @Test
    fun `year prefixed folders sort chronologically`() {
        val folders = sorted(
            "2012_The Avengers",
            "2008_The Incredible Hulk",
            "2010_Iron Man 2",
            "2008_Iron Man",
            "2011_Thor",
        )
        assertEquals(
            listOf(
                "2008_Iron Man",
                "2008_The Incredible Hulk",
                "2010_Iron Man 2",
                "2011_Thor",
                "2012_The Avengers",
            ),
            folders,
        )
    }

    @Test
    fun `case is ignored`() {
        assertEquals(listOf("alpha", "Beta", "gamma"), sorted("gamma", "Beta", "alpha"))
    }

    @Test
    fun `track numbers with and without leading zeros`() {
        assertEquals(
            listOf("1 - Intro.mp3", "02 - Song.mp3", "10 - Outro.mp3"),
            sorted("10 - Outro.mp3", "1 - Intro.mp3", "02 - Song.mp3"),
        )
    }

    @Test
    fun `shorter prefix comes first`() {
        assertEquals(listOf("Iron Man", "Iron Man 2", "Iron Man 3"), sorted("Iron Man 3", "Iron Man", "Iron Man 2"))
    }

    @Test
    fun `comparator is consistent for equal values`() {
        assertEquals(0, NaturalOrderComparator.compare("Thor", "Thor"))
    }
}
