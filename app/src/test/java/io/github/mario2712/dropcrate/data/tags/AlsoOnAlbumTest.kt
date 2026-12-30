package io.github.mario2712.dropcrate.data.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlsoOnAlbumTest {
    @Test
    fun `parse and encode`() {
        assertEquals(AlsoOnAlbum("Westworld Season 2", null, 1, 1), AlsoOnAlbum.parse("Westworld Season 2 | | 1 | 1"))
        assertEquals(AlsoOnAlbum("X", "Ramin Djawadi", null, 3), AlsoOnAlbum.parse(" X | Ramin Djawadi |  | 3 "))
        assertEquals(AlsoOnAlbum("Only Album"), AlsoOnAlbum.parse("Only Album"))
        assertNull(AlsoOnAlbum.parse(" | a | 1 | 1"))
        assertEquals("Westworld Season 2 |  | 1 | 1", AlsoOnAlbum("Westworld Season 2", null, 1, 1).encode())
        assertEquals("Only Album", AlsoOnAlbum("Only Album").encode())
    }

    @Test
    fun `changes write the user text frame and remove it when empty`() {
        val frames = TagChanges(mapOf(TagField.ALSO_ON to "A | | 1 | 1\nB |  |  | 2")).applyTo(emptyList())
        val ut = frames.filterIsInstance<Id3Frame.UserText>().single { it.description == TrackTags.ALSO_ON_DESCRIPTION }
        assertEquals(listOf("A | | 1 | 1", "B |  |  | 2"), ut.values)
        val cleared = TagChanges(mapOf(TagField.ALSO_ON to "")).applyTo(frames)
        assertEquals(0, cleared.count { it is Id3Frame.UserText && it.description == TrackTags.ALSO_ON_DESCRIPTION })
    }
}
