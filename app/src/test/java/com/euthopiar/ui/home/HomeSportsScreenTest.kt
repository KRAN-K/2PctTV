package com.euthopiar.ui.home

import com.euthopiar.ui.sports.SportsChannelRow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import org.junit.Assert.assertEquals
import com.euthopiar.ui.sports.TheSportsDbEvent
import androidx.compose.ui.test.hasContentDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.model.MediaType
import com.euthopiar.core.repository.ProviderRepository
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.sports.EspnSportsClient
import com.euthopiar.ui.sports.SportsScreen
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the real Home and Sports screens against a fixed catalog and fixed scores. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-420dpi")
class HomeSportsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var realTransport: (String) -> String

    private fun items(prefix: String, type: MediaType) = (1..8).map {
        MediaItem(id = "$prefix$it", title = "$prefix title $it", url = "", type = type, posterUrl = null, backdropUrl = "https://example.invalid/$prefix$it.jpg")
    }

    private inner class FakeCatalog : ProviderRepository() {
        override suspend fun getHomeCatalog() = listOf(CatalogRow("Trending Now", items("Trend", MediaType.MOVIE))) +
            (1..10).map { CatalogRow("Movie shelf $it", items("Movie$it-", MediaType.MOVIE)) } +
            CatalogRow("Popular Series", items("Show", MediaType.TV_SERIES))
        override suspend fun getProgressiveHomeRails(offset: Int, limit: Int) = emptyList<CatalogRow>()
        override suspend fun getSportsCatalog() = listOf(CatalogRow("Sports Movies", items("Sport", MediaType.MOVIE)))
        override suspend fun resolveHeroItem(mediaItem: MediaItem, providerName: String?) = mediaItem
    }

    private fun badge(team: String) = when (team) {
        "Chicago Bears" -> """"abbreviation":"CHI","shortDisplayName":"Bears","color":"0b1c3a","alternateColor":"e64100""""
        "Green Bay Packers" -> """"abbreviation":"GB","shortDisplayName":"Packers","color":"204e32","alternateColor":"ffb612""""
        "Kansas City Chiefs" -> """"abbreviation":"KC","shortDisplayName":"Chiefs","color":"e31837","alternateColor":"ffb612""""
        else -> """"abbreviation":"SF","shortDisplayName":"49ers","color":"aa0000","alternateColor":"b3995d""""
    }

    private fun game(id: Int, home: String, away: String, state: String, detail: String, start: Instant, score: String) = """
        {"id":"$id","date":"${start.truncatedTo(ChronoUnit.SECONDS)}","name":"$away at $home",
        "competitions":[{"status":{"type":{"state":"$state","completed":false,"shortDetail":"$detail"}},
        "competitors":[{"homeAway":"home","team":{"displayName":"$home",${badge(home)}},"score":"$score"},
        {"homeAway":"away","team":{"displayName":"$away",${badge(away)}},"score":"$score"}]}]}"""

    @Before
    fun fakeScores() {
        // Still to come, yet on today's schedule whatever time the test runs.
        val endOfToday = LocalDate.now().atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant()
        realTransport = EspnSportsClient.transport
        EspnSportsClient.transport = { url ->
            when {
                "/teams" in url && "/nfl/" in url -> """{"sports":[{"leagues":[{"teams":[
                    {"team":{"id":"25","displayName":"San Francisco 49ers","abbreviation":"SF"}},
                    {"team":{"id":"6","displayName":"Dallas Cowboys","abbreviation":"DAL"}}]}]}]}"""
                "/nfl/" in url -> """{"events":[
                    ${game(1, "Chicago Bears", "Green Bay Packers", "in", "2nd 4:25", Instant.now(), "14")},
                    ${game(2, "Kansas City Chiefs", "San Francisco 49ers", "pre", "12/27 - 4:25 PM EST", endOfToday, "0")}]}"""
                else -> """{"events":[]}"""
            }
        }
    }

    /**
     * Keeps pictures off the network. Besides being slow, decoding a downloaded one on a background
     * thread can abort the whole test process inside Robolectric's native image decoder.
     */
    @Before
    fun blockImages() {
        val noImages = Interceptor { chain -> ErrorResult(null, chain.request, IOException("Images are off in tests")) }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>()).components { add(noImages) }.build()
        )
    }

    @After
    fun restoreScores() {
        EspnSportsClient.transport = realTransport
        SingletonImageLoader.reset()
    }

    @Test
    fun `Home follows the order somebody chose`() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val settings = com.euthopiar.data.preferences.PreferencesRepository.getInstance(app)
        kotlinx.coroutines.runBlocking { settings.updateHomeCategories { it.copy(order = listOf("Movie shelf 7", "Top 10 today", "Popular Series", "Movie shelf 2")) } }
        try {
            val home = HomeViewModel(app, FakeCatalog())
            show { HomeScreen(onMediaClick = {}, onNavigateToSports = {}, viewModel = home) }
            waitForText("Movie shelf 7")
            screenshot("home_own_order")
            compose.waitUntil(20_000) { home.uiState.value is HomeUiState.Success }
            val rows = (home.uiState.value as HomeUiState.Success).filteredRows.map { it.title }
            assertEquals(listOf("Movie shelf 7", "Popular Series", "Movie shelf 2"), rows.take(3))
            assertEquals(12, (home.uiState.value as HomeUiState.Success).catalogRows.size)
        } finally {
            kotlinx.coroutines.runBlocking { settings.updateHomeCategories { com.euthopiar.core.util.HomeCategoryChoices() } }
        }
    }

    private fun waitForText(text: String) = try {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    } catch (timeout: Throwable) {
        screenshot("missing_${text.replace(' ', '_')}")
        throw AssertionError("'$text' never appeared", timeout)
    }

    /** Set SCREENSHOT_DIR to keep pictures of each state. */
    private fun screenshot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        compose.waitForIdle()
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Reduced motion, because the hero's endless auto-advance never lets the test go idle. */
    private fun show(content: @Composable () -> Unit) = compose.setContent {
        EuthopiarTheme {
            CompositionLocalProvider(LocalReduceMotion provides true) { Surface(content = content) }
        }
    }

    private fun showHome() {
        val model = HomeViewModel(ApplicationProvider.getApplicationContext(), FakeCatalog())
        show { HomeScreen(onMediaClick = {}, onNavigateToSports = {}, viewModel = model) }
        waitForText("1 LIVE")
    }

    private fun tab(label: String) = compose.onAllNodes(
        hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)
    ).onFirst()

    @Test
    fun tabsStayBelowTheHeaderWhileScrollingAndSportsTabWorks() {
        showHome()
        screenshot("home_top")
        // Collapsed: only the button, no games.
        val toggle = compose.onNodeWithText("1 LIVE")
        toggle.assertIsDisplayed()
        compose.onNodeWithContentDescription("Green Bay Packers at Chicago Bears, 14 to 14, 2nd 4:25").assertDoesNotExist()
        compose.onNodeWithText("All sports").assertDoesNotExist()

        toggle.performClick()
        compose.onNodeWithText("All sports").assertIsDisplayed()
        compose.onNodeWithContentDescription("Green Bay Packers at Chicago Bears, 14 to 14, 2nd 4:25").assertExists()
        // My team's game leads, even though another game is live.
        val mine = compose.onNode(hasContentDescription("San Francisco 49ers at Kansas City Chiefs", substring = true)).fetchSemanticsNode().boundsInRoot
        val live = compose.onNodeWithContentDescription("Green Bay Packers at Chicago Bears, 14 to 14, 2nd 4:25").fetchSemanticsNode().boundsInRoot
        assertTrue("$mine before $live", mine.right <= live.left)
        screenshot("home_expanded")
        toggle.performClick()
        compose.onNodeWithText("All sports").assertDoesNotExist()

        compose.onNode(hasScrollToKeyAction() and hasScrollToKeyActionVertical()).performScrollToKey("stremio_Movie shelf 8__")
        compose.waitForIdle()
        screenshot("home_scrolled")
        tab("Movies").assertIsDisplayed()
        compose.onNodeWithText("Movie shelf 8").assertIsDisplayed()
        val headerBottom = compose.onAllNodesWithText("2%").onFirst().fetchSemanticsNode().boundsInRoot.bottom
        val tabsTop = tab("Movies").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Tabs at $tabsTop are behind the header, which ends at $headerBottom", tabsTop >= headerBottom)

        tab("Sports").performClick()
        waitForText("Sports Movies")
        compose.waitForIdle()
        screenshot("home_sports_tab")
        tab("Sports").assertIsDisplayed()
    }

    @Test
    fun gamesScrollThemselvesWhileTheFavoriteStays() {
        val games = (0..9).map {
            TheSportsDbEvent("$it", "Away $it at Home $it", "American Football", "NFL", "Home $it", "Away $it", "1", "2", "2026-12-25", "1:00 PM", "In Progress • 2nd", startEpochMillis = 0)
        }
        var opened = ""
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EuthopiarTheme {
                CompositionLocalProvider(LocalReduceMotion provides false) {
                    HomeSportsStrip(games, games[0], expanded = true, onToggle = {}, onOpenSports = null, onOpenGame = { opened = it.id })
                }
            }
        }
        fun game(id: Int) = compose.onNode(hasContentDescription("Away $id at Home $id", substring = true))
        fun left(id: Int) = game(id).fetchSemanticsNode().positionInRoot.x
        compose.mainClock.advanceTimeBy(500)
        val favorite = left(0)
        val start = left(1)
        compose.mainClock.advanceTimeBy(5_000)
        val drifted = left(1)
        assertTrue("moved from $start to $drifted", drifted < start - 50)
        assertEquals(favorite, left(0))

        // A tap on a moving game opens it.
        game(2).performClick()
        compose.mainClock.advanceTimeBy(200)
        assertEquals("2", opened)

        // It reaches the last game, then starts over.
        fun shown(id: Int) = compose.onAllNodes(hasContentDescription("Away $id at Home $id", substring = true)).fetchSemanticsNodes().isNotEmpty()
        var seconds = 0
        while (!shown(9) && seconds++ < 120) compose.mainClock.advanceTimeBy(1_000)
        assertTrue("last game shown", shown(9))
        while (!shown(1) && seconds++ < 160) compose.mainClock.advanceTimeBy(1_000)
        assertTrue("starts over", shown(1))
        assertEquals(favorite, left(0))
    }

    @Test
    fun tappingAGameOpensItsDetails() {
        showHome()
        compose.onNodeWithText("1 LIVE").performClick()
        compose.onNodeWithContentDescription("Green Bay Packers at Chicago Bears, 14 to 14, 2nd 4:25").performClick()
        compose.onNodeWithText("Football • NFL").assertIsDisplayed()
        compose.onNodeWithText("Watch").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Watch").assertDoesNotExist()
    }

    @Test
    fun tickerCanBeHidden() {
        val preferences = PreferencesRepository.getInstance(ApplicationProvider.getApplicationContext())
        showHome()
        try {
            saveTickerSetting(preferences, false)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("1 LIVE").fetchSemanticsNodes().isEmpty() }
        } finally {
            saveTickerSetting(preferences, true)
        }
    }

    @Test
    fun liveButtonFollowsTheSportsPickedOnTheSportsScreen() {
        val preferences = PreferencesRepository.getInstance(ApplicationProvider.getApplicationContext())
        val football = "home_sport_American Football"
        fun picked() = kotlinx.coroutines.runBlocking(Dispatchers.IO) { preferences.sportsOnHome.first() }
        val model = HomeViewModel(ApplicationProvider.getApplicationContext(), FakeCatalog())
        var onHome by mutableStateOf(true)
        try {
            show { if (onHome) HomeScreen(onMediaClick = {}, onNavigateToSports = {}, viewModel = model) else SportsScreen(onManageSources = {}) }
            waitForText("1 LIVE") // Nothing picked yet, so it follows the favorite team's sport.
            onHome = false
            waitForText("Live on Home")
            screenshot("sports_live_on_home")
            compose.onNodeWithTag(football).performScrollTo().assertIsSelected().performClick()
            compose.waitUntil(10_000) { picked() == emptySet<String>() }
            onHome = true
            waitForText("Trending Now")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("LIVE", substring = true).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("Expand sports").assertDoesNotExist()
            screenshot("home_nothing_live")
            onHome = false
            waitForText("Live on Home")
            compose.onNodeWithTag(football).performScrollTo().performClick()
            compose.waitUntil(10_000) { picked() == setOf("American Football") }
            onHome = true
            waitForText("1 LIVE")
        } finally {
            val restore = CoroutineScope(Dispatchers.IO).launch { preferences.setSportsOnHome(setOf("American Football")) }
            compose.waitUntil(10_000) { restore.isCompleted }
        }
    }

    /** Saves away from the main thread. Blocking it can deadlock with the screen's own saves. */
    private fun saveTickerSetting(preferences: PreferencesRepository, enabled: Boolean) {
        val save = CoroutineScope(Dispatchers.IO).launch { preferences.setSportsHomeTopBarEnabled(enabled) }
        compose.waitUntil(10_000) { save.isCompleted }
    }

    @Test
    fun buttonLabelsAreReadableOnTheirButtons() {
        show {
            androidx.compose.foundation.layout.Column {
                SportsChannelRow("Channel one", "Sports", onPlay = {})
                SportsChannelRow("Channel two", null, onPlay = {})
                androidx.compose.material3.OutlinedButton(onClick = {}) { androidx.compose.material3.Text("Outlined") }
                androidx.compose.material3.TextButton(onClick = {}) { androidx.compose.material3.Text("Plain") }
            }
        }
        screenshot("channel_play_buttons")
        fun color(text: String): Color {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onAllNodesWithText(text, useUnmergedTree = true).onFirst()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.color
        }
        assertTrue("dark on the white button, but was ${color("Play")}", color("Play").luminance() < 0.1f)
        assertTrue("light on black, but was ${color("Outlined")}", color("Outlined").luminance() > 0.5f)
        assertTrue("light on black, but was ${color("Plain")}", color("Plain").luminance() > 0.5f)
    }

    @Test
    fun sportsScreenListsUpcomingGamesAndNflTeams() {
        show { SportsScreen(onManageSources = {}) }
        waitForText("Games by date")
        waitForText("Live now")
        screenshot("sports_live_now")
        compose.waitUntil(20_000) {
            runCatching { compose.onNode(hasScrollToKeyAction() and hasScrollToKeyActionVertical()).performScrollToKey("American Football_2") }.isSuccess
        }
        compose.onNodeWithText("San Francisco 49ers at Kansas City Chiefs").assertIsDisplayed()
        screenshot("sports")
        compose.onNode(hasScrollToKeyAction() and hasScrollToKeyActionVertical()).performScrollToKey("sports_controls")
        compose.onNodeWithText("Upcoming").performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToKeyAction() and hasScrollToKeyActionVertical()).performScrollToKey("sports_teams")
        waitForText("My Teams")
        compose.onNodeWithText("NFL teams").performClick()
        waitForText("Dallas Cowboys")
        screenshot("sports_teams")
        compose.onNodeWithText("Dallas Cowboys").assertIsDisplayed()
    }

    private fun hasScrollToKeyActionVertical() =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
}
