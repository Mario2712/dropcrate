package io.github.mario2712.dropcrate.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class WrappedTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private fun at(y: Int, m: Int, d: Int, h: Int = 10) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun play(song: String, time: Long, ms: Long = 180_000, counted: Boolean = true) = Play(song, time, ms, counted, !counted)
    private fun song(id: String, album: Long?) = SongInfo(id, "T-$id", "A-$id", album, "Album $album", 200_000, 2000, true, false, true, 0, "cover-$id")

    private val input = StatsInput(
        plays = listOf(
            play("a", at(2025, 12, 30)),            // Vorjahr: a ist 2026 nicht neu
            play("a", at(2026, 3, 1, 23)),
            play("a", at(2026, 3, 2, 23)),
            play("a", at(2026, 3, 3, 1)),
            play("b", at(2026, 3, 10, 23), ms = 60_000),
            play("c", at(2026, 7, 1, 8), counted = false, ms = 10_000),
        ),
        songs = mapOf("a" to song("a", 1), "b" to song("b", 1), "c" to song("c", 2)),
        artists = mapOf("a" to listOf(Ref(10, "X")), "b" to listOf(Ref(10, "X"), Ref(11, "Y")), "c" to listOf(Ref(11, "Y"))),
        genres = mapOf("a" to listOf(Ref(1, "Rock")), "b" to listOf(Ref(2, "Pop"))),
    )

    @Test
    fun `computes year review`() {
        val w = Wrapped.compute(input, WrappedPeriod.year(2026, zone), zone)
        assertEquals(4, w.plays)
        assertEquals(3 * 180_000L + 60_000 + 10_000, w.totalMs)
        assertEquals(listOf("a", "b"), w.topSongs.map { it.key })
        assertEquals("X", w.topArtists.first().label)
        assertEquals("cover-a", w.topArtists.first().coverKey)
        assertEquals("1", w.topAlbums.first().key)
        assertEquals("Rock", w.topGenres.first().first)
        assertEquals(ListenerType.NIGHT_OWL, w.listenerType)
        assertEquals(3, w.longestStreak)
        assertEquals(2, w.newDiscoveries) // b und c, a lief schon 2025
        assertEquals("b", w.firstDiscovery?.key)
        assertEquals("März", w.favoriteMonth)
    }

    @Test
    fun `empty period`() {
        val w = Wrapped.compute(input, WrappedPeriod.year(2024, zone), zone)
        assertTrue(w.isEmpty)
        assertNull(w.listenerType)
        assertEquals(0, w.longestStreak)
    }

    @Test
    fun `available periods`() {
        val p = WrappedPeriod.available(input.plays, at(2026, 12, 9), zone)
        assertEquals(listOf("y2026", "y2025", "l12"), p.map { it.key })
    }
}
