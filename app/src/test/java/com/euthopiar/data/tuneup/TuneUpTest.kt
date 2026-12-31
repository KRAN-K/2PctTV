package com.euthopiar.data.tuneup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.ui.settings.pages.TuneUpSettingsPage
import com.euthopiar.ui.theme.EuthopiarTheme
import com.euthopiar.ui.theme.LocalReduceMotion
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TuneUpTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = PreferencesRepository.getInstance(context)
    private val health = PlaybackHealth(context)
    private val normal = PlaybackSetup(50, switchSources = false, steadyStart = false, quality = "Auto")
    private val best = PlaybackSetup(100, switchSources = true, steadyStart = true, quality = "Auto")
    private val bad = Health(watchedMs = 30 * 60_000, stalls = 5, stalledMs = 40_000)

    private class Tools(
        var freed: Long = 12_300_000, var addons: Map<String, Boolean> = mapOf("Films" to true, "Sports" to true), var mbps: Double? = 40.0
    ) : TuneUpTools {
        var speedTests = 0
        override suspend fun clean() = freed
        override suspend fun updatePlugins() = 1
        override suspend fun checkAddons() = addons
        override suspend fun speed(): Double? { speedTests++; return mbps }
        override fun tips() = emptyList<String>()
        override val smallMemory = false
    }

    /** The app's manifest does this on a device. */
    @Before fun startWorkManager() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
    }

    @Before @After fun reset() {
        context.getSharedPreferences("tune_up", 0).edit().clear().commit()
        context.getSharedPreferences("playback_health", 0).edit().clear().commit()
        runBlocking { set(normal) }
    }

    private suspend fun set(s: PlaybackSetup) {
        settings.setPlaybackBufferSizeMb(s.bufferMb); settings.setSmartFailoverEnabled(s.switchSources); settings.setDefaultQuality(s.quality)
    }
    private suspend fun current() = PlaybackSetup(
        settings.playbackBufferSizeMb.first(), settings.smartFailoverEnabled.first(), TuneUp.steadyStart(context), settings.defaultQuality.first()
    )
    private fun trouble() { health.add(watchedMs = bad.watchedMs); repeat(bad.stalls) { health.add(stalledMs = 8_000) } }

    // What to change

    @Test fun `good playback is left alone`() {
        assertEquals(normal, TuneUpPlanner.plan(normal, Health(5 * 3_600_000, 3, 9_000), mbps = 5.0).setup)
        // Too little watching to judge.
        assertEquals(normal, TuneUpPlanner.plan(normal, Health(60_000, 3, 9_000)).setup)
    }

    @Test fun `frequent stops get gentle fixes first and a lower picture last`() {
        assertEquals(best, TuneUpPlanner.plan(normal, bad).setup)
        assertEquals(50, TuneUpPlanner.plan(normal, bad, smallMemory = true).setup.bufferMb)
        assertEquals("1080p", TuneUpPlanner.plan(best, bad).setup.quality)
        assertEquals("720p", TuneUpPlanner.plan(best.copy(quality = "1080p"), bad).setup.quality)
        assertEquals("720p", TuneUpPlanner.plan(best.copy(quality = "720p"), bad).setup.quality)
        assertEquals("480p", TuneUpPlanner.plan(best.copy(quality = "480p"), bad).setup.quality)
    }

    @Test fun `a slow connection lowers a chosen picture and never raises it`() {
        assertEquals("720p", TuneUpPlanner.plan(normal.copy(quality = "1080p"), Health(), mbps = 6.0).setup.quality)
        assertEquals("480p", TuneUpPlanner.plan(normal.copy(quality = "480p"), Health(), mbps = 200.0).setup.quality)
        assertEquals("Auto", TuneUpPlanner.plan(normal, Health(), mbps = 2.0).setup.quality)
    }

    @Test fun `the connection tip fits the connection`() {
        assertNull(TuneUpPlanner.connectionTip(true, 2_412, -80))
        assertNull(TuneUpPlanner.connectionTip(false, 5_180, -50))
        assertNull(TuneUpPlanner.connectionTip(false, -1, -127))
        assertTrue(TuneUpPlanner.connectionTip(false, 2_437, -50)!!.contains("2.4 GHz"))
        assertTrue(TuneUpPlanner.connectionTip(false, 5_180, -80)!!.contains("weak"))
    }

    // Measuring

    @Test fun `only stops that a viewer notices count`() {
        var now = 0L
        val meter = PlaybackMeter(health) { now }
        fun state(s: Int, after: Long = 0) { now += after; meter.onPlaybackStateChanged(s) }
        meter.onPlayWhenReadyChanged(true, 1)
        state(Player.STATE_BUFFERING); state(Player.STATE_READY, 4_000) // starting up
        meter.onIsPlayingChanged(true)
        assertTrue(PlaybackMeter.isWatching)
        now += 60_000
        meter.onIsPlayingChanged(false)
        state(Player.STATE_BUFFERING); state(Player.STATE_READY, 3_000) // a real stop
        meter.onIsPlayingChanged(true)
        state(Player.STATE_BUFFERING, 1_000); state(Player.STATE_READY, 100) // too short to notice
        val here = Player.PositionInfo(null, 0, null, null, 0, 0, 0, 0, 0)
        meter.onPositionDiscontinuity(here, here, Player.DISCONTINUITY_REASON_SEEK)
        state(Player.STATE_BUFFERING); state(Player.STATE_READY, 5_000) // after a skip
        meter.close()
        assertFalse(PlaybackMeter.isWatching)
        assertEquals(Health(66_100, 1, 3_000), health.read())
    }

    @Test fun `it follows the real player`() {
        val player = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
        val seen = mutableListOf<String>()
        val meter = PlaybackMeter(health)
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { seen += "jump$reason" }
            override fun onPlaybackStateChanged(playbackState: Int) { seen += "state$playbackState" }
        })
        player.addListener(meter)
        val wav = File(context.cacheDir, "quiet.wav").apply { writeBytes(quietWav(seconds = 20)) }
        fun until(what: String, done: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!done()) {
                assertTrue("Never reached: $what, saw $seen, ${player.playerError}", System.currentTimeMillis() < end)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(10, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(2)
            }
        }
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(wav)))
        player.playWhenReady = true
        player.prepare()
        until("ready") { player.playbackState == Player.STATE_READY }
        seen.clear()
        player.seekTo(10_000)
        until("ready again") { "state3" in seen }
        // The skip is reported before its loading, which is how the meter tells it from a stop.
        assertTrue("$seen", seen.indexOf("jump1") in 0 until seen.indexOf("state2"))
        meter.close()
        player.release()
        assertEquals(0, health.read().stalls)
    }

    private fun quietWav(seconds: Int): ByteArray {
        val size = 8_000 * 2 * seconds
        return java.nio.ByteBuffer.allocate(44 + size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(8_000).putInt(16_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array()
    }

    @Test fun `a week later old numbers are gone`() {
        var day = 100L
        val health = PlaybackHealth(context) { day }
        health.add(watchedMs = 1_000); health.add(stalledMs = 700)
        day = 106; assertEquals(Health(1_000, 1, 700), health.read())
        day = 107; assertEquals(Health(), health.read())
        health.add(watchedMs = 5); assertEquals(1, context.getSharedPreferences("playback_health", 0).all.size)
    }

    @Test fun `the speed test measures a real download`() {
        val chunk = ByteArray(250_000)
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        Thread {
            while (true) {
                val call = try { server.accept() } catch (_: IOException) { return@Thread }
                call.use {
                    val asked = it.getInputStream().bufferedReader().run { readLine().also { while (!readLine().isNullOrEmpty()) Unit } }
                    val out = it.getOutputStream()
                    if ("/ok" in asked) {
                        out.write("HTTP/1.1 200 OK\r\nContent-Length: ${12 * chunk.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        repeat(12) { out.write(chunk); out.flush(); Thread.sleep(100) } // about 20 Mbps
                    } else {
                        out.write("HTTP/1.1 429 No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                }
            }
        }.start()
        try {
            val base = "http://127.0.0.1:${server.localPort}"
            val mbps = runBlocking { SpeedTest("$base/ok", OkHttpClient()).run() }!!
            assertTrue("$mbps", mbps in 8.0..30.0)
            assertNull(runBlocking { SpeedTest("$base/no", OkHttpClient()).run() })
        } finally {
            server.close()
        }
        assertNull(runBlocking { SpeedTest("http://127.0.0.1:1/", OkHttpClient()).run() })
    }

    // Running

    @Test fun `a run fixes trouble, says so, and can be undone`() = runBlocking {
        trouble()
        val tuneUp = TuneUp(context, Tools(), health, this)
        tuneUp.run(atNight = false)
        assertEquals(best, current())
        val lines = tuneUp.state.value.report!!.lines
        assertTrue("$lines", "Cleaned up 12.3 MB" in lines && "Updated 1 plugin" in lines && "All 2 add-ons are answering" in lines && "Speed: 40 Mbps, fast enough for 4K" in lines)
        assertEquals(Health(), health.read())
        assertTrue(tuneUp.state.value.canUndo)

        settings.setSmartFailoverEnabled(true)
        settings.setPlaybackBufferSizeMb(75) // the person's own choice since then
        tuneUp.undo()
        coroutineContext[kotlinx.coroutines.Job]!!.children.forEach { it.join() }
        assertEquals(normal.copy(bufferMb = 75), current())
        assertFalse(tuneUp.state.value.canUndo)
    }

    @Test fun `nothing changes when adjusting is off, and the night run skips the speed test`() = runBlocking {
        trouble()
        val tools = Tools()
        val tuneUp = TuneUp(context, tools, health)
        tuneUp.setAdjusts(false)
        tuneUp.run(atNight = true)
        assertEquals(normal, current())
        assertEquals(0, tools.speedTests)
        assertTrue(tuneUp.state.value.report!!.atNight)
    }

    @Test fun `silent add-ons are named, but not when nothing answers`() = runBlocking {
        val tools = Tools(addons = mapOf("Films" to true, "Sports" to false), mbps = null)
        val tuneUp = TuneUp(context, tools, health)
        tuneUp.run(atNight = false)
        assertTrue(tuneUp.state.value.report!!.lines.any { it.startsWith("Not answering: Sports.") })
        assertTrue("The speed test couldn't be reached" in tuneUp.state.value.report!!.lines)
        tools.addons = mapOf("Films" to false, "Sports" to false)
        tuneUp.run(atNight = false)
        assertFalse(tuneUp.state.value.report!!.lines.any { it.contains("Sports") })
    }

    // At night

    @Test fun `the next run is at the chosen hour`() {
        fun at(text: String) = ZonedDateTime.parse(text)
        assertEquals(at("2026-05-02T03:00-04:00[America/Toronto]"), NightTuneUpWorker.nextRun(at("2026-05-01T22:10-04:00[America/Toronto]"), 3))
        assertEquals(at("2026-05-01T03:00-04:00[America/Toronto]"), NightTuneUpWorker.nextRun(at("2026-05-01T00:10-04:00[America/Toronto]"), 3))
        assertEquals(at("2026-05-02T03:00-04:00[America/Toronto]"), NightTuneUpWorker.nextRun(at("2026-05-01T03:00-04:00[America/Toronto]"), 3))
        // The hour that is skipped when clocks change still gives a time.
        assertNotNull(NightTuneUpWorker.nextRun(at("2026-03-07T22:00-05:00[America/Toronto]"), 2))
        assertTrue(NightTuneUpWorker.isNight(at("2026-05-01T04:30-04:00[America/Toronto]"), 3))
        assertFalse(NightTuneUpWorker.isNight(at("2026-05-01T19:00-04:00[America/Toronto]"), 3))
    }

    @Test fun `the switch schedules the run and cancels it`() {
        val tuneUp = TuneUp(context, Tools(), health)
        fun jobs() = WorkManager.getInstance(context).getWorkInfosForUniqueWork(NightTuneUpWorker.NAME).get().filter { !it.state.isFinished }
        tuneUp.setNightHour(3)
        tuneUp.setNightHour(4)
        val job = jobs().single()
        assertEquals(WorkInfo.State.ENQUEUED, job.state)
        assertEquals(NightTuneUpWorker.nextRun(ZonedDateTime.now(), 4).toInstant().toEpochMilli(), job.nextScheduleTimeMillis)
        NightTuneUpWorker.schedule(context, replace = false)
        assertEquals(job.id, jobs().single().id)
        tuneUp.setNightHour(null)
        assertTrue(jobs().isEmpty())
    }

    // The page

    @Test fun `the page runs it and shows what happened`() {
        trouble()
        val tuneUp = TuneUp(context, Tools(addons = mapOf("Films" to true, "Sports" to false)), health)
        compose.setContent {
            EuthopiarTheme { CompositionLocalProvider(LocalReduceMotion provides true) { TuneUpSettingsPage(onBack = {}, tuneUp = tuneUp) } }
        }
        compose.onNodeWithText("Tune up now").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Undo playback changes").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cleaned up 12.3 MB", substring = true).assertIsDisplayed()
        shot("tuneup-done")
        compose.onNodeWithText("Run by itself every night").performScrollTo().performClick()
        compose.onNodeWithText("Around 3 AM", substring = true).assertExists()
        compose.onNodeWithText("5 AM").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(5, TuneUp.nightHour(context))
        compose.onNodeWithText("Switch source when one stalls").performScrollTo()
        shot("tuneup-night")
        tuneUp.setNightHour(null)
    }

    private fun shot(name: String) {
        val folder = System.getenv("SCREENSHOT_DIR") ?: return
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(image)) }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
