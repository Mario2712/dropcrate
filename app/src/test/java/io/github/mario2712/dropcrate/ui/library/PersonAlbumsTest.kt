package io.github.mario2712.dropcrate.ui.library

import io.github.mario2712.dropcrate.data.db.AlbumRow
import io.github.mario2712.dropcrate.data.db.PersonRole
import io.github.mario2712.dropcrate.data.library.Compilations
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonAlbumsTest {
    private val comp = Compilations(Compilations.DEFAULT_NAMES)
    private fun album(id: Long, artist: String) = AlbumRow(id, "Album $id", artist, 2000, 1, null)
    private val albums = listOf(album(1, "Metallica"), album(2, "Various Artists"), album(3, "Marianne Faithfull; Metallica"), album(4, ""))

    @Test
    fun `artist page splits own guest and compilation albums`() {
        val g = groupPersonAlbums(albums, LibDest.Person(9, "marianne faithfull", PersonRole.ARTIST), comp)
        assertEquals(listOf(3L, 4L), g.own.map { it.albumId })
        assertEquals(listOf(1L), g.guest.map { it.albumId })
        assertEquals(listOf(2L), g.compilations.map { it.albumId })
    }

    @Test
    fun `album artist page keeps everything as own`() {
        val g = groupPersonAlbums(albums, LibDest.Person(9, "Various Artists", PersonRole.ALBUM_ARTIST), comp)
        assertEquals(4, g.own.size)
    }

    @Test
    fun `composers have no guest section`() {
        val g = groupPersonAlbums(albums, LibDest.Person(9, "X", PersonRole.COMPOSER), comp)
        assertEquals(listOf(1L, 3L, 4L), g.own.map { it.albumId })
        assertEquals(emptyList<AlbumRow>(), g.guest)
    }

    @Test
    fun `singles holders are grouped separately`() {
        val list = listOf(
            AlbumRow(1, "Nightmare", "Avenged Sevenfold", 2010, 11, null),
            AlbumRow(2, "Non-Album Tracks 2010", "Avenged Sevenfold", 2010, 1, null),
            AlbumRow(3, "Non-Album Tracks 2011", "Avenged Sevenfold", 2011, 2, null),
        )
        val singles = io.github.mario2712.dropcrate.data.library.SingleTracks(io.github.mario2712.dropcrate.data.library.SingleTracks.DEFAULT_PREFIXES)
        val g = groupPersonAlbums(list, LibDest.Person(1, "Avenged Sevenfold", PersonRole.ARTIST), comp, singles)
        assertEquals(listOf(1L), g.own.map { it.albumId })
        assertEquals(listOf(2L, 3L), g.singles.map { it.albumId })
    }
}
