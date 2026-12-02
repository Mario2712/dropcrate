package io.github.mario2712.dropcrate.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatTest {
    private fun ms(d: Int = 0, h: Int = 0, m: Int = 0, s: Int = 0) = (((d * 24L + h) * 60 + m) * 60 + s) * 1000

    @Test
    fun `total duration formats`() {
        assertEquals("35:55", formatTotalDuration(ms(m = 35, s = 55)))
        assertEquals("1:05:28", formatTotalDuration(ms(h = 1, m = 5, s = 28)))
        assertEquals("23:59:59", formatTotalDuration(ms(h = 23, m = 59, s = 59)))
        assertEquals("1 Tag 0:00:00", formatTotalDuration(ms(d = 1)))
        assertEquals("3 Tage 4:12:33", formatTotalDuration(ms(d = 3, h = 4, m = 12, s = 33)))
        assertEquals("40 Titel · 2:35:10", songSummary(40, ms(h = 2, m = 35, s = 10)))
        assertEquals("1 Titel", songSummary(1, 0))
    }
}
