package io.github.mario2712.dropcrate.ui

import io.github.mario2712.dropcrate.ui.library.formatDuration
import io.github.mario2712.dropcrate.ui.player.stripLrcTimestamps
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTest {
    @Test
    fun `lrc timestamps are removed`() {
        assertEquals("Hello\nWorld\nPlain", stripLrcTimestamps("[00:12.34]Hello\n[01:02]World\nPlain"))
        assertEquals("Line", stripLrcTimestamps("[00:01.000] Line"))
    }

    @Test
    fun `duration formatting`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("3:35", formatDuration(215_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
