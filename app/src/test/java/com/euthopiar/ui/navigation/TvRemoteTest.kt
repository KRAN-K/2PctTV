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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isEnabled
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
import com.euthopiar.core.addons.AddonBehaviorHints
import com.euthopiar.core.addons.AddonManifest
import com.euthopiar.core.addons.AddonRepository
import com.euthopiar.core.addons.AddonsUiState
import com.euthopiar.core.addons.ManagedAddon
import com.euthopiar.R
import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.model.CastMember
import com.euthopiar.core.model.EpisodeItem
import com.euthopiar.core.model.MediaDetail
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.model.MediaType
import com.euthopiar.core.repository.ProviderRepository
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.components.TouchOnly
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.home.HomeViewModel
import com.euthopiar.ui.profile.ProfileGate
import com.euthopiar.ui.sports.EspnSportsClient
import com.euthopiar.ui.details.MediaDetailsUiState
import com.euthopiar.ui.details.MediaDetailsViewModel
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
import kotlinx.coroutines.flow.MutableStateFlow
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

    private inner class FakeCatalog(private val name: String = "Movie", private val count: Int = 8) : ProviderRepository() {
        override suspend fun getHomeCatalog() =
            (1..count).map { CatalogRow("$name shelf $it", items("$name$it-")) }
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

    private fun reload(catalog: ProviderRepository) {
        HomeViewModel::class.java.getDeclaredField("repository").apply { isAccessible = true }.set(homeModel(), catalog)
        compose.runOnUiThread { homeModel()!!.loadCatalog() }
    }

    /** The saved or online titles can be replaced by newer ones while someone is looking at Home. */
    @Test
    fun newTitlesKeepTheFocusOnPlay() {
        showApp()
        for (name in listOf("Fresh", "Newer")) {
            reload(FakeCatalog(name, 3))
            waitUntil("$name titles to load") {
                ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS) // With nothing moving on screen, waiting alone does not run the load.
                (homeModel()!!.uiState.value as? com.euthopiar.ui.home.HomeUiState.Success)?.heroItems?.firstOrNull()?.title?.startsWith(name) == true
            }
            compose.waitForIdle()
            assertTrue(here(), here().startsWith("Play"))
        }
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertTrue(here(), "Newer" in here())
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

    /** Goes down the page, and along each row, noting every button seen and every one reached. */
    private fun unreachable(page: String): List<String> {
        val seen = mutableMapOf<Int, String>()
        val reached = mutableSetOf<Int>()
        val path = mutableListOf<String>()
        fun look(): Int? {
            compose.onAllNodes(hasClickAction() and isEnabled()).fetchSemanticsNodes()
                .filter { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 && it.boundsInRoot.left >= 0 }
                // Backgrounds, and copies of the button they sit in.
                .filter { node -> TouchOnly !in node.config && generateSequence(node.parent) { it.parent }.none { TouchOnly in it.config && SemanticsActions.OnClick !in it.config } }
                // OK on a search box starts typing in the field inside it.
                .filterNot { SemanticsActions.SetText in it.config && generateSequence(it.parent) { up -> up.parent }.any { up -> SemanticsActions.OnClick in up.config } }
                // The Back button pinned over a scrolled page. Remotes have their own.
                .filterNot { describe(it).startsWith("Back @200,8 ") }
                .forEach { seen[it.id] = describe(it) }
            val at = focused()
            assertTrue("$page: the remote is on nothing after $path", at != null && describe(at) != "page")
            path += describe(at!!)
            return at.id.also { reached += it }
        }
        fun runAlong(key: Int) = repeat(12) {
            val before = focused()?.id
            press(key)
            if (railOpen()) press(KeyEvent.KEYCODE_BACK)
            if (look() == before) return
        }
        look()
        // Pages may start below a search box or a Back button.
        for (step in 1..10) { val before = focused()?.id; press(KeyEvent.KEYCODE_DPAD_UP); if (look() == before) break }
        for (step in 1..90) {
            runAlong(KeyEvent.KEYCODE_DPAD_RIGHT)
            runAlong(KeyEvent.KEYCODE_DPAD_LEFT)
            val before = focused()?.id
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            if (look() == before) break
            // A very long list: what is on screen now has not had its turn.
            if (step == 90) compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node -> seen.remove(node.id) }
        }
        // With two columns that walk ends in the left one. Cross over and come back up the other.
        if (seen.keys.any { it !in reached }) {
            press(KeyEvent.KEYCODE_DPAD_RIGHT); look()
            val edge = focused()!!.boundsInRoot.left
            for (step in 1..12) {
                runAlong(KeyEvent.KEYCODE_DPAD_RIGHT)
                for (left in 1..12) {
                    if (focused()!!.boundsInRoot.let { it.left <= edge + 1 && it.width > 300 }) break
                    val before = focused()!!
                    press(KeyEvent.KEYCODE_DPAD_LEFT)
                    if (railOpen()) press(KeyEvent.KEYCODE_BACK)
                    if (focused()!!.boundsInRoot.left < edge - 1) { press(KeyEvent.KEYCODE_DPAD_RIGHT); look(); break }
                    if (look() == before.id) break
                }
                press(KeyEvent.KEYCODE_DPAD_UP); look()
            }
        }
        val missed = seen.filterKeys { it !in reached }.values.toList()
        if (missed.isNotEmpty()) println("PATH $page: ${path.joinToString(" > ")}")
        return missed
    }

    private fun railOpen() = compose.onAllNodesWithText("Library").fetchSemanticsNodes().any { it.positionInRoot.x in 0f..200f } &&
        compose.onAllNodesWithText("Home").fetchSemanticsNodes().any { it.positionInRoot.x in 0f..200f }

    private fun reachesEverythingOn(vararg routes: String, first: () -> Unit = {}) {
        showApp()
        val missed = routes.associateWith { page ->
            compose.runOnUiThread { controller.navigate(page) }
            waitUntil("the remote to land on $page") { route()?.startsWith(page.substringBefore('?').substringBeforeLast("/1")) == true && here() != "page" && here() != "nothing" }
            first()
            waitUntil("the update check to end") { compose.onAllNodesWithText("Checking", substring = true).fetchSemanticsNodes().isEmpty() }
            waitUntil("the remote to settle on $page") { here() != "page" && here() != "nothing" }
            screenshot("tv_" + page.substringBefore('?').replace('/', '_'))
            unreachable(page).also { compose.runOnUiThread { controller.popBackStack() }; compose.waitForIdle() }
        }.filterValues { it.isNotEmpty() }
        assertTrue("The remote can't reach: ${missed.entries.joinToString("\n")}", missed.isEmpty())
    }

    /** A selected item near the top makes the page try to scroll past its top, which must not go on forever. */
    @Test
    fun theTopOfHomeSettles() {
        showApp()
        repeat(3) {
            val up = (1..4).map { press(KeyEvent.KEYCODE_DPAD_UP); here() }
            assertTrue("something is selected: $up", up.none { it == "page" || it == "nothing" })
            repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        }
    }

    @Test fun remoteReachesSettings() = reachesEverythingOn("settings")
    @Test fun remoteReachesPlayback() = reachesEverythingOn("settings/playback")
    @Test fun remoteReachesAppearance() = reachesEverythingOn("settings/appearance")
    @Test fun remoteReachesAccounts() = reachesEverythingOn("settings/integrations", "settings/custom_links")
    @Test fun remoteReachesPlugins() = reachesEverythingOn("settings/plugins")
    private fun pluginTab(rights: Int): () -> Unit = {
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(rights) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
    }
    /** Two add-ons with every button, in place of the real ones, whose buttons appear whenever their server answers. */
    private fun giveFixedAddons() {
        val repository = AddonRepository.getInstance(context)
        waitUntil("the saved add-ons to load") { ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); repository.uiState.value.addons.isNotEmpty() }
        @Suppress("UNCHECKED_CAST")
        val state = AddonRepository::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(repository) as MutableStateFlow<AddonsUiState>
        state.value = AddonsUiState(addons = listOf("One", "Two").map { name ->
            ManagedAddon(
                manifestUrl = "https://$name.invalid/manifest.json", userSetName = "Add-on $name",
                manifest = AddonManifest(id = name, name = name, behaviorHints = AddonBehaviorHints(configurable = true))
            )
        })
    }
    @Test fun remoteReachesAddons() = reachesEverythingOn("settings/plugins", first = {
        giveFixedAddons()
        pluginTab(1)()
    })
    @Test fun remoteReachesScrapers() = reachesEverythingOn("settings/plugins", first = pluginTab(2))
    @Test fun remoteReachesSports() = reachesEverythingOn("sports")
    @Test fun remoteReachesDetails() = reachesEverythingOn("details/1?provider=x&type=TV_SERIES&title=A%20show") {
        val store = controller.currentBackStackEntry!!.viewModelStore
        val model = store.keys().firstNotNullOf { store[it] as? MediaDetailsViewModel }
        waitUntil("the lookup to end") { model.uiState.value !is MediaDetailsUiState.Loading }
        val show = MediaDetail(
            id = "1", title = "A show", url = "", posterUrl = null, backdropUrl = null, type = MediaType.TV_SERIES, year = 2024,
            synopsis = "Something happens. ".repeat(30), genres = listOf("Drama"), rating = "8.1", provider = "x",
            episodes = (1..2).flatMap { season -> (1..4).map { EpisodeItem("$season-$it", "Part $it", season, it, "", description = "It goes on.") } },
            cast = (1..8).map { CastMember("$it", "Actor $it", "Role $it") }, recommendations = items("More"),
        )
        @Suppress("UNCHECKED_CAST")
        val state = MediaDetailsViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(model) as MutableStateFlow<MediaDetailsUiState>
        compose.runOnUiThread { state.value = MediaDetailsUiState.Success(show) }
        compose.waitForIdle()
    }
    @Test fun remoteReachesStorageAndVpn() = reachesEverythingOn("settings/storage", "settings/vpn", "settings/tune_up")
    @Test fun remoteReachesUpdatesAndAbout() = reachesEverythingOn("settings/updates", "settings/about", "settings/tv_companion")
    @Test fun remoteReachesSearchLibraryAndSports() = reachesEverythingOn("search", "library", "sports/sources")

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
