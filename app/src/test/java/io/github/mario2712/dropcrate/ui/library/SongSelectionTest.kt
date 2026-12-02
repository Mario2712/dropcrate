package io.github.mario2712.dropcrate.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongSelectionTest {
    @Test
    fun `toggle select all and clear`() {
        val s = SongSelection()
        assertFalse(s.active)
        s.toggle("b")
        assertTrue(s.active)
        assertTrue(s.isSelected("b"))
        s.visibleIds = listOf("a", "b", "c")
        s.selectAll()
        assertEquals(3, s.count)
        s.toggle("a")
        assertEquals(listOf("b", "c"), s.orderedIds())
        s.clear()
        assertFalse(s.active)
    }

    @Test
    fun `order follows the list and keeps unknown ids at the end`() {
        assertEquals(listOf("a", "c", "x"), SongSelection.order(setOf("x", "c", "a"), listOf("a", "b", "c")))
    }

    @Test
    fun `group keys and queue label`() {
        assertEquals("p:ARTIST:5", GroupKeys.person(io.github.mario2712.dropcrate.data.db.PersonRole.ARTIST, 5))
        assertEquals("f:Rock/Paramore", GroupKeys.folder("Rock/Paramore"))
        assertEquals("Paramore + Hayley Williams", GroupKeys.queueLabel(listOf("Paramore", "Hayley Williams")))
        assertEquals("A + B + C + 2 weitere", GroupKeys.queueLabel(listOf("A", "B", "C", "D", "E")))
    }
}
