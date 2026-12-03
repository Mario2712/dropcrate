package io.github.mario2712.dropcrate.playback

import io.github.mario2712.dropcrate.data.library.SingleTracks
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaArtistTest {
    private val singles = SingleTracks(SingleTracks.DEFAULT_PREFIXES)

    @Test
    fun `album only when enabled and not a singles holder`() {
        assertEquals("Paramore", MediaItemFactory.mediaArtist("Paramore", "Riot!", withAlbum = false, singles = singles))
        assertEquals("Paramore · Riot!", MediaItemFactory.mediaArtist("Paramore", "Riot!", withAlbum = true, singles = singles))
        assertEquals("Paramore", MediaItemFactory.mediaArtist("Paramore", "Non-Album Tracks 2010", withAlbum = true, singles = singles))
        assertEquals("Paramore", MediaItemFactory.mediaArtist("Paramore", "  ", withAlbum = true, singles = singles))
        assertEquals("Riot!", MediaItemFactory.mediaArtist(null, "Riot!", withAlbum = true, singles = singles))
    }
}
