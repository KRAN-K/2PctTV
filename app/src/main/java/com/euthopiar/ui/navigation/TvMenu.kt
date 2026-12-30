package com.euthopiar.ui.navigation

import androidx.compose.ui.platform.LocalView
import com.euthopiar.ui.components.moveRemote
import com.euthopiar.ui.components.RemoteFocus
import com.euthopiar.ui.components.OK_KEYS
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay

/** The side menu on TV. It stays off screen until the viewer presses Left at the edge of a page. */
@Stable
internal class TvMenuState {
    var highlighted: NavTab? by mutableStateOf(null)
        private set
    val isOpen: Boolean get() = highlighted != null

    fun open(current: NavTab) { highlighted = current }
    fun close() { highlighted = null }
    fun move(step: Int) {
        val tabs = NavTab.entries
        highlighted = highlighted?.let { tabs[(it.ordinal + step).coerceIn(0, tabs.lastIndex)] }
    }
}

/**
 * Lets a remote open and use [menu] from the page this wraps. The page keeps its focus while the
 * menu is open, so closing it puts the viewer back exactly where they were.
 *
 * It also makes sure something on the page can take the remote's presses after [route] changes,
 * because the item that had focus is gone by then.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.tvRemoteNavigation(
    menu: TvMenuState,
    route: String,
    /** False on pages without the menu, such as details and the player. */
    menuAvailable: Boolean,
    onSelect: (NavTab) -> Unit
): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val page = remember { FocusRequester() }
    var pageFocused by remember { mutableStateOf(false) }
    var itemFocused by remember { mutableStateOf(false) }

    LaunchedEffect(route) { menu.close() }
    // Runs again when the focused item goes away, such as a deleted download.
    LaunchedEffect(route, itemFocused, RemoteFocus.popupOpen) {
        if (itemFocused || RemoteFocus.popupOpen) return@LaunchedEffect
        // Pages load at their own pace, and some pick their own starting point.
        repeat(40) {
            delay(150)
            if (itemFocused) return@LaunchedEffect
            if (!pageFocused) runCatching { page.requestFocus() }
            focusManager.moveFocus(FocusDirection.Enter)
        }
    }

    this
        .onPreviewKeyEvent { event ->
            val target = menu.highlighted ?: return@onPreviewKeyEvent false
            val down = event.type == KeyEventType.KeyDown
            when (event.key) {
                Key.DirectionUp -> if (down) menu.move(-1)
                Key.DirectionDown -> if (down) menu.move(1)
                Key.DirectionLeft -> Unit
                // Act on release, so the page never sees half of a press.
                in OK_KEYS -> if (!down) { menu.close(); onSelect(target) }
                Key.DirectionRight, Key.Back, Key.Escape, Key.Menu -> if (!down) menu.close()
                else -> return@onPreviewKeyEvent false
            }
            true
        }
        .onKeyEvent { event ->
            if (!menuAvailable || event.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> {
                    // Holding Left runs along a row; only a fresh press at its end opens the menu.
                    val moved = moveRemote(view, focusManager, FocusDirection.Left)
                    if (!moved && !RemoteFocus.popupOpen && event.nativeKeyEvent.repeatCount == 0) menu.open(currentTab(route))
                    true
                }
                Key.Menu -> { if (!RemoteFocus.popupOpen) menu.open(currentTab(route)); true }
                else -> false
            }
        }
        .focusRequester(page)
        .onFocusChanged {
            pageFocused = it.hasFocus
            itemFocused = it.hasFocus && !it.isFocused
        }
        .focusable()
}

private fun currentTab(route: String): NavTab {
    val normalized = normalizeNavTabRoute(route)
    return NavTab.entries.firstOrNull { it.route == normalized } ?: NavTab.HOME
}
