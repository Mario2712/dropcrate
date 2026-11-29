package io.github.mario2712.dropcrate.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompilationsTest {
    private val c = Compilations(Compilations.DEFAULT_NAMES)

    @Test
    fun `default names are recognised ignoring case and spaces`() {
        assertTrue(c.isCompilationArtist("Various Artists"))
        assertTrue(c.isCompilationArtist("  various artists "))
        assertTrue(c.isCompilationArtist("VA"))
        assertTrue(c.isCompilationArtist("Verschiedene Interpreten"))
    }

    @Test
    fun `normal artists and empty values are not compilations`() {
        assertFalse(c.isCompilationArtist("Metallica"))
        assertFalse(c.isCompilationArtist("Various Artists & Friends"))
        assertFalse(c.isCompilationArtist(""))
        assertFalse(c.isCompilationArtist(null))
    }

    @Test
    fun `custom list and preferred name`() {
        val own = Compilations(listOf(" Sampler ", "Soundtrack"))
        assertTrue(own.isCompilationArtist("soundtrack"))
        assertFalse(own.isCompilationArtist("Various Artists"))
        assertEquals("Sampler", own.preferredName)
        assertEquals("Various Artists", Compilations(emptyList()).preferredName)
    }
}
