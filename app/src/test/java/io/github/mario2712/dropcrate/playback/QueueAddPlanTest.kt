package io.github.mario2712.dropcrate.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueAddPlanTest {
    @Test
    fun `only songs not yet in the queue are added`() {
        val p = QueueAddPlan.plan(listOf("a", "b", "c"), listOf("b", "d", "a", "e", "d"))
        assertEquals(listOf("d", "e"), p.toAdd)
        assertEquals(2, p.skipped)
    }

    @Test
    fun `everything already present`() {
        val p = QueueAddPlan.plan(listOf("a", "b"), listOf("a"))
        assertEquals(emptyList<String>(), p.toAdd)
        assertEquals(1, p.skipped)
    }
}
