package io.github.mario2712.dropcrate.data.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleTracksTest {
    private val s = SingleTracks(SingleTracks.DEFAULT_PREFIXES)

    @Test
    fun `recognises year suffixed holders`() {
        assertTrue(s.isSinglesAlbum("Non-Album Tracks 2010"))
        assertTrue(s.isSinglesAlbum("non-album tracks (2011)"))
        assertTrue(s.isSinglesAlbum("Non-Album Tracks"))
        assertTrue(s.isSinglesAlbum("Non-Album Tracks - 2012"))
    }

    @Test
    fun `other albums are not holders`() {
        assertFalse(s.isSinglesAlbum("Nightmare"))
        assertFalse(s.isSinglesAlbum("Non-Album Trackside"))
        assertFalse(s.isSinglesAlbum(null))
    }

    @Test
    fun `custom prefixes and label`() {
        val own = SingleTracks(listOf("Singles", "Non-Album"))
        assertTrue(own.isSinglesAlbum("Singles 1999"))
        assertTrue(own.isSinglesAlbum("Non-Album Tracks 2010"))
        assertEquals("Singles", own.label)
    }

    @Test
    fun `year parsing and range`() {
        assertEquals(2010, SingleTracks.yearOf("Non-Album Tracks 2010", 1999))
        assertEquals(1999, SingleTracks.yearOf("Non-Album Tracks", 1999))
        assertNull(SingleTracks.yearOf("Non-Album Tracks", null))
        assertEquals("2010–2023", SingleTracks.yearRange(listOf(2012, 2010, 2023)))
        assertEquals("2010", SingleTracks.yearRange(listOf(2010)))
        assertNull(SingleTracks.yearRange(emptyList()))
    }
}
