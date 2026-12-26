package com.euthopiar.ui.sports

import com.euthopiar.ui.player.PlayerSidePanelType
import com.euthopiar.ui.player.PlayerScreen
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import android.view.KeyEvent
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.euthopiar.core.addons.AddonRepository
import com.euthopiar.core.addons.ManagedAddon
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.core.model.StreamSource
import com.euthopiar.core.model.MediaType
import com.euthopiar.ui.navigation.buildGamePlayerRoute
import com.euthopiar.ui.player.PlayerViewModel
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * From a game to the player, against an add-on served from this machine. The first stream it offers
 * has expired and the second works.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class SportsWatchFlowTest {
    /** Buttons refuse focus in touch mode, which has to be off before the window opens. */
    @get:Rule(order = 0)
    val touchMode = object : TestWatcher() {
        override fun starting(description: Description) =
            InstrumentationRegistry.getInstrumentation().setInTouchMode(!description.methodName.startsWith("remote"))
        override fun finished(description: Description) = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val requests = CopyOnWriteArrayList<String>()
    private val threads = Executors.newCachedThreadPool()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val base get() = "http://127.0.0.1:${server.localPort}"
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val realTransport = EspnSportsClient.transport
    private val gameId = "local:49ers-chiefs"

    private fun respond(path: String): Pair<String, ByteArray>? = when (path) {
        "/manifest.json" -> "application/json" to """{"id":"local","name":"Local Sports","version":"1.0.0","types":["tv"],
            "resources":["catalog","stream"],"idPrefixes":["local:"],
            "catalogs":[{"type":"tv","id":"live","name":"Live Events"}]}""".toByteArray()
        "/catalog/tv/live.json" -> "application/json" to """{"metas":[
            {"id":"local:other","type":"tv","name":"NFL: Dallas Cowboys @ New York Giants"},
            {"id":"local:gone","type":"tv","name":"NFL: 49ers vs Chiefs (backup)"},
            {"id":"$gameId","type":"tv","name":"NFL: SF 49ers @ KC Chiefs"}]}""".toByteArray()
        "/stream/tv/$gameId.json" -> "application/json" to """{"streams":[
            {"name":"Expired 1080p","url":"$base/expired.m3u8"},
            {"name":"Working 720p","url":"$base/working.m3u8"}]}""".toByteArray()
        "/stream/tv/local:gone.json" -> "application/json" to """{"streams":[]}""".toByteArray()
        "/playlist.m3u8" -> "application/x-mpegURL" to "#EXTM3U\n#EXTINF:-1 group-title=\"Sports\",Netflix HD\n#EXTVLCOPT:http-user-agent=2PctTV-Test\n$base/working.m3u8\n".toByteArray()
        "/working.m3u8" -> "application/vnd.apple.mpegurl" to
            "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:4.0,\nsegment1.ts\n#EXTINF:4.0,\nsegment2.ts\n".toByteArray()
        // Valid but empty transport stream packets.
        "/segment1.ts", "/segment2.ts" -> "video/mp2t" to ByteArray(188 * 50) { i ->
            when (i % 188) { 0 -> 0x47; 1 -> 0x1F; 3 -> 0x10; else -> 0xFF }.toByte()
        }
        else -> null
    }

    private fun serve(socket: Socket) = socket.use {
        val input = it.getInputStream().bufferedReader()
        val request = input.readLine() ?: return@use
        while (!input.readLine().isNullOrEmpty()) Unit
        val path = URLDecoder.decode(request.split(" ")[1].substringBefore('?'), "UTF-8")
        requests += path
        val (type, body) = respond(path) ?: ("text/plain" to ByteArray(0))
        val status = if (respond(path) == null) "410 Gone" else "200 OK"
        val output = it.getOutputStream()
        output.write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        if (!request.startsWith("HEAD")) output.write(body)
        output.flush()
    }

    @Before
    fun start() {
        threads.execute {
            // Closing the server ends the loop.
            runCatching { while (true) server.accept().let { socket -> threads.execute { runCatching { serve(socket) } } } }
        }
        EspnSportsClient.transport = { url ->
            if ("/nfl/" in url && "/teams" !in url) """{"events":[{"id":"1","date":"${Instant.now().minusSeconds(600).toString().take(16)}Z",
                "name":"San Francisco 49ers at Kansas City Chiefs",
                "competitions":[{"status":{"type":{"state":"in","completed":false,"shortDetail":"1st 5:12"}},
                "geoBroadcasts":[{"type":{"shortName":"Streaming"},"market":{"type":"National"},"media":{"shortName":"Netflix"}}],"competitors":[
                {"homeAway":"home","score":"7","team":{"displayName":"Kansas City Chiefs","shortDisplayName":"Chiefs","abbreviation":"KC"}},
                {"homeAway":"away","score":"3","team":{"displayName":"San Francisco 49ers","shortDisplayName":"49ers","abbreviation":"SF"}}]}]}]}"""
            else """{"events":[]}"""
        }
        val noImages = Interceptor { chain -> ErrorResult(null, chain.request, IOException("Images are off in tests")) }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(context).components { add(noImages) }.build())
        setAddons(listOf(ManagedAddon("$base/manifest.json")))
        waitFor("the add-on's manifest") { AddonRepository.getInstance(context).uiState.value.addons.single().manifest != null }
    }

    @After
    fun stop() {
        EspnSportsClient.transport = realTransport
        SingletonImageLoader.reset()
        server.close()
        threads.shutdownNow()
    }

    private fun setAddons(addons: List<ManagedAddon>) {
        val repository = AddonRepository.getInstance(context)
        val done = CoroutineScope(Dispatchers.IO).async { repository.initialize(); repository.restoreAddons(addons) }
        waitFor("add-ons to save") { done.isCompleted }
    }

    private fun waitFor(what: String, seconds: Int = 20, condition: () -> Boolean) {
        val deadline = System.nanoTime() + seconds * 1_000_000_000L
        while (!condition()) {
            if (System.nanoTime() > deadline) throw AssertionError("Timed out waiting for $what. Requests: $requests")
            // Simulated time only moves when told to, and the player relies on timers.
            ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
            Thread.sleep(20)
        }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Set SCREENSHOT_DIR to keep pictures of the details screen. */
    private fun screenshot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        compose.waitForIdle()
        val view = (compose.onNode(isDialog()).fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun showSports(): () -> NavHostController {
        lateinit var controller: NavHostController
        compose.setContent {
            EuthopiarTheme {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    Surface {
                        controller = rememberNavController()
                        NavHost(controller, startDestination = "sports") {
                            composable("sports") {
                                SportsScreen(
                                    onManageSources = {},
                                    onPlayGame = { event, option -> controller.navigate(buildGamePlayerRoute(event, option)) }
                                )
                            }
                            composable(
                                "player/{mediaId}?provider={provider}&type={type}&episodeData={episodeData}&mediaTitle={mediaTitle}&episodeTitle={episodeTitle}&season={season}&episode={episode}&directUrl={directUrl}&directHeaders={directHeaders}",
                                arguments = listOf("season", "episode").map { navArgument(it) { type = NavType.IntType } } + listOf("directUrl", "directHeaders").map { navArgument(it) { type = NavType.StringType; nullable = true; defaultValue = null } }
                            ) { entry ->
                                val route = entry.arguments!!
                                Text("Player ${route.getString("type")} ${route.getString("episodeData")} ${route.getString("mediaTitle")} ${route.getString("directUrl")} ${route.getString("directHeaders")}")
                            }
                        }
                    }
                }
            }
        }
        return { controller }
    }

    @Test
    fun watchListsSourcesOpensThePlayerAndBackReturnsToTheGame() {
        val controller = showSports()
        waitForText("Live now")
        waitForText("Game details")
        compose.onNodeWithText("Game details").performClick()
        compose.onNodeWithText("3 – 7").assertIsDisplayed()
        compose.onNodeWithText("Football • NFL").assertIsDisplayed()
        compose.onNodeWithText("Open Netflix").performClick()
        assertEquals("https://www.netflix.com", shadowOf(context).nextStartedActivity.dataString)
        screenshot("game_details")
        assertTrue("nothing is searched before Watch", requests.none { "catalog" in it })

        compose.onNodeWithText("Watch").performClick()
        waitForText("Choose a source")
        screenshot("game_sources")
        compose.onNodeWithText("Cowboys", substring = true).assertDoesNotExist()
        compose.onNode(hasText("No working stream right now") and hasClickAction()).assertIsNotEnabled()
        val source = compose.onNode(hasText("NFL: SF 49ers @ KC Chiefs") and hasClickAction())
        source.assertIsEnabled()

        source.performClick()
        waitForText("Player LIVE_TV $gameId San Francisco 49ers at Kansas City Chiefs")
        compose.runOnUiThread { controller().popBackStack() }
        waitForText("Choose a source")
        compose.onNodeWithText("3 – 7").assertIsDisplayed()
    }

    @Test
    fun configuredM3uChannelMatchesBroadcastAndNavigatesWithDirectUrl() {
        val preferences = PreferencesRepository.getInstance(context)
        val saved = CoroutineScope(Dispatchers.IO).async { preferences.setSportsM3uPlaylistUrl("$base/playlist.m3u8") }
        waitFor("M3U playlist preference") { saved.isCompleted }
        try {
            val controller = showSports()
            waitForText("Game details")
            compose.onNodeWithText("Game details").performClick()
            compose.onNodeWithText("Watch").performClick()
            waitForText("Netflix HD")
            compose.onNodeWithText("Netflix HD").performClick()
            waitForText("Player LIVE_TV")
            compose.onNodeWithText("$base/working.m3u8", substring = true).assertIsDisplayed()
            compose.onNodeWithText("2PctTV-Test", substring = true).assertIsDisplayed()
        } finally {
            val cleared = CoroutineScope(Dispatchers.IO).async { preferences.setSportsM3uPlaylistUrl("") }
            waitFor("M3U playlist preference cleanup") { cleared.isCompleted }
        }
    }

    @Test
    fun withoutALiveAddOnItSaysSo() {
        setAddons(listOf(ManagedAddon("$base/manifest.json", enabled = false)))
        showSports()
        waitForText("Game details")
        compose.onNodeWithText("Game details").performClick()
        compose.onNodeWithText("Watch").performClick()
        waitForText("No live TV or sports add-on is turned on.")
        compose.onNodeWithText("Manage add-ons").assertIsDisplayed()
        screenshot("game_no_addons")
    }

    private fun withPlayer(test: (PlayerViewModel) -> Unit) {
        val player = PlayerViewModel(context)
        val store = ViewModelStore().apply { put("player", player) }
        try {
            player.loadStream(gameId, gameId, "Local Sports", MediaType.LIVE_TV, "San Francisco 49ers at Kansas City Chiefs")
            waitFor("both sources") { player.uiState.value.availableServers.size == 2 }
            test(player)
        } finally {
            store.clear()
        }
    }

    private fun PlayerViewModel.source(name: String) =
        uiState.value.availableServers.first { name in it.streamSource.url }

    private fun assertWorkingStreamLoads(player: PlayerViewModel) {
        waitFor("video to load") { "/segment1.ts" in requests }
        assertTrue(player.uiState.value.isLiveStream)
        assertEquals("$base/working.m3u8", player.getPlayer()?.currentMediaItem?.localConfiguration?.uri.toString())
    }

    @Test
    fun directM3uStreamStartsInTheExistingPlayer() {
        val player = PlayerViewModel(context)
        val store = ViewModelStore().apply { put("player", player) }
        try {
            player.loadStream(
                gameId,
                gameId,
                "M3U playlist",
                MediaType.LIVE_TV,
                "San Francisco 49ers at Kansas City Chiefs",
                directStream = StreamSource(
                    url = "$base/working.m3u8",
                    serverName = "M3U playlist",
                    headers = mapOf("User-Agent" to "2PctTV-Test"),
                    isLive = true
                )
            )
            assertWorkingStreamLoads(player)
        } finally {
            store.clear()
        }
    }

    @Test
    fun anExpiredStreamShowsAnErrorAndAnotherSourceCanBeChosen() = withPlayer { player ->
        player.selectServer(player.source("expired"))
        waitFor("the player to report the expired stream") { player.uiState.value.userError != null }
        assertTrue("/expired.m3u8" in requests)
        player.selectServer(player.source("working"))
        assertWorkingStreamLoads(player)
    }

    @Test
    fun withAutomaticSwitchingOnTheExpiredStreamIsReplaced() = withPlayer { player ->
        player.setSmartFailoverEnabled(true)
        try {
            player.selectServer(player.source("expired"))
            waitFor("the player to switch") { player.uiState.value.selectedServer == player.source("working") }
            assertTrue("/expired.m3u8" in requests)
            assertWorkingStreamLoads(player)
        } finally {
            player.setSmartFailoverEnabled(false)
            ShadowLooper.idleMainLooper()
        }
    }

    /** On TV the arrows must reach the player's buttons, not only seek. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun remoteReachesThePlayersButtons() = withPlayer { player ->
        shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        compose.setContent {
            EuthopiarTheme {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    PlayerScreen(mediaId = gameId, provider = gameId, type = "LIVE_TV", onBack = {}, viewModel = player)
                }
            }
        }
        fun here() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()?.let { node ->
            "${node.config.getOrNull(SemanticsProperties.ContentDescription) ?: node.config.getOrNull(SemanticsProperties.Text)} @${node.positionInRoot}"
        }
        fun press(code: Int): String? {
            compose.runOnUiThread {
                compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            }
            compose.mainClock.advanceTimeBy(500)
            return here()
        }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnUiThread { player.hideControls() }
        compose.mainClock.advanceTimeBy(1_000)

        press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("Up brings up the controls", player.uiState.value.controlsVisible)
        val stops = linkedSetOf(press(KeyEvent.KEYCODE_DPAD_DOWN))
        repeat(8) { stops += press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        repeat(2) { stops += press(KeyEvent.KEYCODE_DPAD_DOWN) }
        repeat(8) { stops += press(KeyEvent.KEYCODE_DPAD_LEFT) }
        for (button in listOf("Audio Tracks", "Subtitles", "Stream Sources", "Player Settings")) {
            assertTrue("$button not reached: $stops", stops.any { it != null && button in it })
        }

        compose.runOnUiThread { player.openSidePanel(PlayerSidePanelType.SOURCES) }
        compose.mainClock.advanceTimeBy(1_500)
        val inPanel = linkedSetOf<String?>()
        repeat(6) { inPanel += press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        val x = compose.onAllNodes(isFocused()).fetchSemanticsNodes().last().positionInRoot.x
        assertTrue("stays in the panel: x=$x $inPanel", x > 900)
        assertTrue("moves in the panel: $inPanel", inPanel.size >= 2)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(PlayerSidePanelType.NONE, player.uiState.value.activeSidePanel)
    }
}
