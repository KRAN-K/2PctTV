package com.euthopiar.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TvPlayerRemoteTest {
    private fun action(horizontal: Boolean, controls: Boolean, panel: Boolean = false, live: Boolean = false, sinceSeek: Long = 60_000) =
        tvArrowAction(horizontal, panel, controls, live, sinceSeek)

    @Test
    fun pictureAlone() {
        assertEquals(TvArrowAction.SEEK, action(horizontal = true, controls = false))
        assertEquals(TvArrowAction.SHOW_CONTROLS, action(horizontal = false, controls = false))
        assertEquals("live video cannot seek", TvArrowAction.SHOW_CONTROLS, action(horizontal = true, controls = false, live = true))
    }

    @Test
    fun controlsShowing() {
        assertEquals(TvArrowAction.MOVE_FOCUS, action(horizontal = true, controls = true))
        assertEquals(TvArrowAction.MOVE_FOCUS, action(horizontal = false, controls = true))
        assertEquals("a run of presses keeps seeking", TvArrowAction.SEEK, action(horizontal = true, controls = true, sinceSeek = 400))
        assertEquals("Up and Down always move", TvArrowAction.MOVE_FOCUS, action(horizontal = false, controls = true, sinceSeek = 400))
    }

    @Test
    fun openPanelAlwaysGetsTheArrows() {
        assertEquals(TvArrowAction.MOVE_FOCUS, action(horizontal = true, controls = false, panel = true, sinceSeek = 100))
    }
}
