package com.euthopiar.ui.navigation

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.euthopiar.R
import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.model.MediaType
import com.euthopiar.core.repository.ProviderRepository
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.home.HomeViewModel
import com.euthopiar.ui.profile.ProfileGate
import com.euthopiar.ui.sports.EspnSportsClient
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.pressable
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Drives the whole app the way a TV remote does: real key presses, one at a time, at TV size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvRemoteTest {
    /** A TV has no touch screen, and in touch mode buttons refuse focus. Must be set before the window opens. */
    @get:Rule(order = 0)
    val noTouch = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        override fun after() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val realTransport = EspnSportsClient.transport
    private lateinit var controller: NavHostController

    private fun items(prefix: String) = (1..8).map {
        MediaItem(id = "$prefix$it", title = "$prefix title $it", url = "", type = MediaType.MOVIE, posterUrl = null, backdropUrl = "https://example.invalid/$prefix$it.jpg")
    }

    private inner class FakeCatalog : ProviderRepository() {
        override suspend fun getHomeCatalog() =
            (1..8).map { CatalogRow("Movie shelf $it", items("Movie$it-")) }
        override suspend fun getProgressiveHomeRails(offset: Int, limit: Int) = emptyList<CatalogRow>()
        override suspend fun getSportsCatalog() = emptyList<CatalogRow>()
        override suspend fun resolveHeroItem(mediaItem: MediaItem, providerName: String?) = mediaItem
    }

    @Before
    fun setUp() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        EspnSportsClient.transport = { url ->
            if ("/nfl/" in url && "/teams" !in url) """{"events":[{"id":"1","date":"${Instant.now().toString().take(16)}Z","name":"Packers at Bears",
                "competitions":[{"status":{"type":{"state":"in","completed":false,"shortDetail":"2nd 4:25"}},"competitors":[
                {"homeAway":"home","score":"14","team":{"displayName":"Chicago Bears","shortDisplayName":"Bears","abbreviation":"CHI"}},
                {"homeAway":"away","score":"7","team":{"displayName":"Green Bay Packers","shortDisplayName":"Packers","abbreviation":"GB"}}]}]}]}"""
            else """{"events":[]}"""
        }
        val noImages = Interceptor { chain -> ErrorResult(null, chain.request, IOException("Images are off in tests")) }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(noImages) }.build())
        val preferences = PreferencesRepository.getInstance(context)
        val saved = CoroutineScope(Dispatchers.IO).async {
            preferences.setFirstRunCompleted(true)
            preferences.setLastAppVersion("9")
            preferences.setWalkthroughCompletedVersion("9")
            preferences.setAutoCheckUpdates(false) // Or a newer real release puts its update window over the app.
        }
        while (!saved.isCompleted) { ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); Thread.sleep(10) }
        ProfileGate.chosen = true
    }

    @After
    fun tearDown() {
        EspnSportsClient.transport = realTransport
        SingletonImageLoader.reset()
        ProfileGate.chosen = false
    }

    private fun showApp() {
        compose.setContent {
            EuthopiarTheme {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    controller = rememberNavController()
                    AppNavHost(controller)
                }
            }
        }
        // The app builds its own Home model; give it fixed rows instead of the network.
        compose.waitUntil(20_000) { runCatching { homeModel() }.getOrNull() != null }
        HomeViewModel::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(homeModel(), FakeCatalog())
        compose.runOnUiThread { homeModel()!!.loadCatalog() }
        waitForText("Play")
        waitForText("1 LIVE")
        waitUntil("Play to be focused") { here().startsWith("Play") }
    }

    private fun homeModel(): HomeViewModel? {
        val store = controller.getBackStackEntry("home").viewModelStore
        return store.keys().firstNotNullOfOrNull { store[it] as? HomeViewModel }
    }

    private fun waitUntil(what: String, condition: () -> Boolean) = try {
        compose.waitUntil(20_000, condition)
    } catch (timeout: Throwable) {
        screenshot("tv_missing"); throw AssertionError("Never happened: $what. Focus: ${focused()?.let(::describe)}", timeout)
    }

    private fun waitForText(text: String) = waitUntil("'$text' on screen") {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun press(code: Int) {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    private fun focused(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()

    private fun describe(node: SemanticsNode): String {
        val c = node.config
        val label = c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: c.getOrNull(SemanticsProperties.Text)?.joinToString()
        val b: Rect = node.boundsInRoot
        return if (b.width > 1800 && b.height > 1000) "page" else "$label @${b.left.toInt()},${b.top.toInt()} ${b.width.toInt()}x${b.height.toInt()}"
    }

    private fun here() = focused()?.let(::describe) ?: "nothing"

    private fun route() = controller.currentDestination?.route

    private fun railLeft() = compose.onAllNodesWithText("Library").onFirst().fetchSemanticsNode().positionInRoot.x

    private fun screenshot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun remoteWalksHomeAndOpensTheHiddenMenu() {
        showApp()
        screenshot("tv_home")

        val scores = compose.onAllNodesWithText("1 LIVE").onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("live scores are in view and uncovered: $scores", scores.top > 0 && scores.left >= 0 && scores.height > 40)
        assertTrue("menu starts off screen, but is at ${railLeft()}", railLeft() < 0)

        val visited = mutableListOf(here())
        repeat(7) {
            press(KeyEvent.KEYCODE_DPAD_DOWN); visited += here()
        }
        screenshot("tv_home_down")
        assertEquals("every press moves: $visited", visited.size, visited.toSet().size)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        val second = here()
        assertNotEquals(visited.last(), second)
        // Page updates must not pull the remote back to the top.
        compose.runOnUiThread { homeModel()!!.loadCatalog() }
        compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle()
        assertEquals(second, here())

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals("Left goes back along the row", visited.last(), here())
        assertTrue(railLeft() < 0)
        var edge = here()
        while (true) {
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            if (here() == edge) break
            edge = here()
        }
        screenshot("tv_menu")
        assertTrue("menu is open", railLeft() >= 0)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("Right closes it", railLeft() < 0)
        assertEquals("and focus is where it was", edge, here())

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_BACK)
        assertTrue("Back closes it", railLeft() < 0)
        assertEquals("home", route())

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("sports", route())
        assertTrue("choosing a tab closes it", railLeft() < 0)
        waitUntil("the remote to land on the new page") { here() != "page" && here() != "nothing" }

        screenshot("tv_sports")
    }

    @Test
    fun okOpensTheFocusedTitle() {
        showApp()
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        val from = here()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        waitUntil("details to open from $from") { route()?.startsWith("details") == true }
        waitUntil("the remote to land on details") { here() != "page" && here() != "nothing" }

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(railLeftOrHidden())
        compose.runOnUiThread { controller.popBackStack() }
        waitUntil("focus on home again") { route() == "home" && here() != "page" && here() != "nothing" }

    }

    private fun railLeftOrHidden() =
        compose.onAllNodesWithText("Library").fetchSemanticsNodes().none { it.positionInRoot.x >= 0 && it.boundsInRoot.width > 0 }

    @Test
    fun oneStopPerButtonAndOkPressesIt() {
        var pressed = ""
        compose.setContent {
            EuthopiarTheme {
                Row {
                    listOf("a", "b", "c").forEach { name ->
                        Box(Modifier.testTag(name).tvFocusable().pressable(debounceIntervalMs = 0) { pressed += name }.size(60.dp)) { Text(name) }
                    }
                }
            }
        }
        compose.onNodeWithTag("a").requestFocus()
        compose.onNodeWithTag("a").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithTag("b").assertIsFocused()
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals("ab", pressed)
    }

    @Test
    fun tvLauncherTileHasAPicture() {
        val info = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertEquals(R.drawable.tv_banner, info.banner)
        val art = context.getDrawable(info.banner)!!
        assertEquals(16f / 9f, art.intrinsicWidth / art.intrinsicHeight.toFloat(), 0.01f)
        assertFalse(art.intrinsicWidth < 320)
    }
}
