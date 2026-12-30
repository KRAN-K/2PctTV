package com.euthopiar.ui.navigation

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.euthopiar.core.model.MediaType
import com.euthopiar.ui.components.EuthopiarGlassDialog
import com.euthopiar.ui.components.GlassOverlayHostLayer
import com.euthopiar.ui.components.GlassOverlayHostState
import com.euthopiar.ui.components.LocalGlassOverlayHost
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.details.sheets.MediaDetailsActionSheet
import com.euthopiar.ui.longpress.LongPressHost
import com.euthopiar.ui.longpress.LongPressSheetStyle
import com.euthopiar.ui.longpress.SheetActions
import com.euthopiar.ui.longpress.SheetItem
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.pressable
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Menus and dialogs over a page: the remote must move into them, stay there, and come back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvPopupTest {
    @get:Rule(order = 0)
    val noTouch = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        override fun after() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var open by mutableStateOf(false)
    private var clicks = 0

    /** A page of three buttons. Holding OK on one opens [popup]. */
    private fun show(inWindow: Boolean = true, popup: @Composable () -> Unit) {
        val host = GlassOverlayHostState()
        compose.setContent {
            EuthopiarTheme {
                CompositionLocalProvider(LocalReduceMotion provides true, LocalGlassOverlayHost provides host.takeIf { inWindow }) {
                    Box(Modifier.fillMaxSize()) {
                        Column {
                            repeat(3) {
                                Box(Modifier.testTag("page$it").tvFocusable().pressable(debounceIntervalMs = 0, onLongClick = { open = true }) { clicks++ }.size(120.dp)) { Text("page $it") }
                            }
                        }
                        if (open) popup()
                        GlassOverlayHostLayer(host, null)
                    }
                }
            }
        }
        compose.onNodeWithTag("page1").requestFocus()
        compose.onNodeWithTag("page1").assertIsFocused()
    }

    private fun key(code: Int, action: Int, repeat: Int = 0) {
        compose.runOnUiThread {
            // Dialogs have a window of their own, and that is where the system sends the keys.
            val root = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
            val event = KeyEvent(0, 0, action, code, repeat)
            if (root != null) root.dispatchKeyEvent(event) else compose.activity.dispatchKeyEvent(event)
        }
        settle()
    }

    private fun settle() { compose.waitForIdle(); compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }

    private fun press(code: Int) { key(code, KeyEvent.ACTION_DOWN); key(code, KeyEvent.ACTION_UP) }

    private fun holdOk() {
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN)
        repeat(3) { key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN, it + 1) }
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP)
    }

    private fun focus(): String {
        val nodes = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        val c = nodes.lastOrNull()?.config ?: return "nothing"
        return c.getOrNull(SemanticsProperties.TestTag) ?: c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: c.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "unnamed ${nodes.last().boundsInRoot}"
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val node = compose.onAllNodes(isFocused()).fetchSemanticsNodes().last()
        val view = (node.root as ViewRootForTest).view
        val image = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(image)) }
        File(dir, "$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun staysInsideAndComesBack(name: String) {
        holdOk()
        assertTrue("$name opened", open)
        assertEquals("letting go of OK presses nothing", 0, clicks)
        val stops = mutableSetOf(focus())
        listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT).forEach { way ->
            repeat(8) { press(way); stops += focus() }
        }
        screenshot("tv_popup_$name")
        assertTrue("$name keeps the remote: $stops", stops.none { it.startsWith("page") || it == "nothing" || it.startsWith("unnamed") })
        assertTrue("$name has more than one stop: $stops", stops.size > 1)
        assertTrue("$name is still open", open)
        compose.runOnUiThread { open = false }
        settle()
        assertEquals("page1", focus())
    }

    private val item = SheetItem("1", "A film", 2024, MediaType.MOVIE, posterUrl = null)
    private val actions = SheetActions(onPlay = { clicks++ }, onToggleWatchlist = {}, onShare = {}, onOpenDetails = {}, onAddToPlaylist = {})

    private fun sheet(style: LongPressSheetStyle) {
        show { LongPressHost(item, style, actions, onDismiss = { open = false }) }
        staysInsideAndComesBack(style.name.lowercase())
    }

    @Test fun heroPeek() = sheet(LongPressSheetStyle.HERO_PEEK)
    @Test fun glassMenu() = sheet(LongPressSheetStyle.GLASS_MENU)
    @Test fun tintedResume() = sheet(LongPressSheetStyle.TINTED_RESUME)
    @Test fun trailerCard() = sheet(LongPressSheetStyle.TRAILER_CARD)
    @Test fun pillActions() = sheet(LongPressSheetStyle.PILL_ACTIONS)
    @Test fun reactionList() = sheet(LongPressSheetStyle.REACTION_LIST)

    @Composable private fun Question() = EuthopiarGlassDialog(title = "Sure?", onConfirm = {}, onDismissRequest = { open = false })
    @Test fun dialogInThePage() { show { Question() }; staysInsideAndComesBack("dialog") }
    @Test fun dialogInItsOwnWindow() { show(inWindow = false) { Question() }; staysInsideAndComesBack("dialog_window") }

    @Test fun watchlistSheet() {
        show { MediaDetailsActionSheet("1", "A film", onDismiss = { open = false }) }
        staysInsideAndComesBack("watchlist")
    }

    @Test fun aShortPressStillClicks() {
        show {}
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(2, clicks)
        assertTrue(!open)
    }

    /** `indication = null` hides the highlight, so it is only for backgrounds and controls that draw their own. */
    @Test fun everyControlShowsWhenTheRemoteIsOnIt() {
        val ownHighlight = setOf("PlayerTokens.kt", "Motion.kt", "LiquidGlassEffects.kt", "DownloadTokens.kt", "TvFocus.kt")
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val hidden = root.walk().filter { it.extension == "kt" && it.name !in ownHighlight }.flatMap { file ->
            val lines = file.readLines()
            lines.indices.filter { "indication = null" in lines[it] }.filter { i ->
                lines.subList(maxOf(0, i - 6), i).none { "touchOnly()" in it || "tvFocusable(" in it }
            }.map { "${file.name}:${it + 1}" }
        }.toList()
        assertEquals(emptyList<String>(), hidden)
    }
}
