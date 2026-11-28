package io.github.mario2712.dropcrate.data.playlist

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayCountTrackerTest {

    private var now = 0L
    private val played = mutableListOf<String>()
    private val skipped = mutableListOf<String>()
    data class Event(val songId: String, val startedAt: Long, val listenedMs: Long, val counted: Boolean, val skipped: Boolean)
    private val events = mutableListOf<Event>()
    private val t = PlayCountTracker({ now }, { played += it }, { skipped += it }) { id, start, ms, c, s -> events += Event(id, start, ms, c, s) }

    private fun listen(ms: Long) {
        t.onPlayingChanged(true)
        now += ms
        t.onPlayingChanged(false)
    }

    @Test
    fun `threshold is half the duration but at most four minutes`() {
        assertEquals(90_000, PlayCountTracker.threshold(180_000))
        assertEquals(240_000, PlayCountTracker.threshold(900_000))
    }

    @Test
    fun `counts once after half the duration`() {
        t.onTrackChanged("a", 200_000, userSkip = false)
        listen(60_000)
        assertEquals(emptyList<String>(), played)
        listen(50_000)
        assertEquals(listOf("a"), played)
        listen(100_000)
        assertEquals(listOf("a"), played)
    }

    @Test
    fun `pauses do not count as listening`() {
        t.onTrackChanged("a", 200_000, userSkip = false)
        listen(50_000)
        now += 500_000 // Pause
        listen(40_000)
        assertEquals(emptyList<String>(), played)
    }

    @Test
    fun `tick detects threshold while playing`() {
        t.onTrackChanged("a", 100_000, userSkip = false)
        t.onPlayingChanged(true)
        now += 60_000
        t.tick()
        assertEquals(listOf("a"), played)
    }

    @Test
    fun `long tracks count after four minutes`() {
        t.onTrackChanged("long", 1_200_000, userSkip = false)
        listen(240_000)
        assertEquals(listOf("long"), played)
    }

    @Test
    fun `user skip before threshold counts as skip`() {
        t.onTrackChanged("a", 200_000, userSkip = false)
        listen(10_000)
        t.onTrackChanged("b", 200_000, userSkip = true)
        assertEquals(listOf("a"), skipped)
        assertEquals(emptyList<String>(), played)
    }

    @Test
    fun `automatic transition before threshold is not a skip`() {
        t.onTrackChanged("a", 200_000, userSkip = false)
        listen(10_000)
        t.onTrackChanged("b", 200_000, userSkip = false)
        assertEquals(emptyList<String>(), skipped)
    }

    @Test
    fun `skipping after it was counted is not a skip`() {
        t.onTrackChanged("a", 100_000, userSkip = false)
        listen(60_000)
        t.onTrackChanged("b", 100_000, userSkip = true)
        assertEquals(listOf("a"), played)
        assertEquals(emptyList<String>(), skipped)
    }

    @Test
    fun `listening time continues across track change while playing`() {
        t.onTrackChanged("a", 100_000, userSkip = false)
        t.onPlayingChanged(true)
        now += 10_000
        t.onTrackChanged("b", 100_000, userSkip = false)
        now += 50_000
        t.tick()
        assertEquals(listOf("b"), played)
    }

    @Test
    fun `unknown duration is resolved later`() {
        t.onTrackChanged("a", 0, userSkip = false)
        listen(70_000)
        assertEquals(emptyList<String>(), played)
        t.onDurationKnown(120_000)
        assertEquals(listOf("a"), played)
    }

    @Test
    fun `repeat of same song counts again`() {
        t.onTrackChanged("a", 100_000, userSkip = false)
        listen(60_000)
        t.onTrackChanged("a", 100_000, userSkip = false)
        listen(60_000)
        assertEquals(listOf("a", "a"), played)
    }

    @Test
    fun `protocol event for counted play with start time`() {
        now = 1_000
        t.onTrackChanged("a", 100_000, userSkip = false)
        listen(60_000)
        t.onTrackChanged("b", 100_000, userSkip = false)
        assertEquals(listOf(Event("a", 1_000, 60_000, counted = true, skipped = false)), events)
    }

    @Test
    fun `protocol event for skip but not for very short accidental plays`() {
        t.onTrackChanged("a", 200_000, userSkip = false)
        listen(2_000)
        t.onTrackChanged("b", 200_000, userSkip = false) // nur 2 s, kein Skip → kein Eintrag
        assertEquals(emptyList<Event>(), events)
        listen(1_000)
        t.onTrackChanged("c", 200_000, userSkip = true) // Skip → Eintrag, auch wenn kurz
        assertEquals(listOf("b"), events.map { it.songId })
        assertEquals(true, events.single().skipped)
    }

    @Test
    fun `flush writes current track without skip`() {
        t.onTrackChanged("a", 300_000, userSkip = false)
        listen(30_000)
        t.flush()
        assertEquals(listOf(Event("a", 0, 30_000, counted = false, skipped = false)), events)
        t.flush()
        assertEquals(1, events.size)
    }
}
