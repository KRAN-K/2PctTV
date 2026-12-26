package com.euthopiar.ui.player

/** What an arrow press on a remote does in the player. */
internal enum class TvArrowAction { MOVE_FOCUS, SEEK, SHOW_CONTROLS }

/**
 * Arrows move between buttons whenever there are buttons to move between. With the picture alone on
 * screen, Left and Right seek and Up and Down bring up the controls. Seeking shows the controls too,
 * so a run of Left or Right presses keeps seeking until [msSinceSeek] says the viewer paused.
 */
internal fun tvArrowAction(
    horizontal: Boolean,
    panelOpen: Boolean,
    controlsVisible: Boolean,
    isLive: Boolean,
    msSinceSeek: Long
): TvArrowAction = when {
    panelOpen -> TvArrowAction.MOVE_FOCUS
    horizontal && !isLive && (!controlsVisible || msSinceSeek < 1_500L) -> TvArrowAction.SEEK
    controlsVisible -> TvArrowAction.MOVE_FOCUS
    else -> TvArrowAction.SHOW_CONTROLS
}
