package com.euthopiar.data.tuneup

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.euthopiar.app.DevicePerformanceProfile
import com.euthopiar.app.plugin.PluginRepositoryService
import com.euthopiar.core.addons.AddonRepository
import com.euthopiar.core.js.network.httpRequestRaw
import com.euthopiar.core.p2p.P2pStreamingEngine
import com.euthopiar.data.cache.AppCacheManager
import com.euthopiar.data.preferences.PreferencesRepository
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class TuneUpReport(val time: Long, val atNight: Boolean, val lines: List<String>)

data class TuneUpState(
    /** What it is doing right now, or null when idle. */
    val step: String? = null,
    val report: TuneUpReport? = null,
    val canUndo: Boolean = false,
    val nightHour: Int? = null,
    val adjusts: Boolean = true,
    val steadyStart: Boolean = false,
    val health: Health = Health()
)

/** The outside world, so that tests can stand in for it. */
interface TuneUpTools {
    /** Bytes freed. */
    suspend fun clean(): Long
    suspend fun updatePlugins(): Int
    /** Name of each add-on in use, and whether it answered. */
    suspend fun checkAddons(): Map<String, Boolean>
    suspend fun speed(): Double?
    fun tips(): List<String>
    val smallMemory: Boolean
}

class TuneUp internal constructor(
    context: Context,
    private val tools: TuneUpTools,
    private val health: PlaybackHealth = PlaybackHealth(context),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val app = context.applicationContext
    private val settings = PreferencesRepository.getInstance(app)
    private val prefs = prefs(app)
    private val running = Mutex()
    private val _state = MutableStateFlow(TuneUpState())
    val state: StateFlow<TuneUpState> = _state.asStateFlow()

    init { refresh() }

    fun refresh() = _state.update {
        it.copy(
            report = readReport(),
            canUndo = prefs.contains(BEFORE),
            nightHour = nightHour(app),
            adjusts = prefs.getBoolean(ADJUST, true),
            steadyStart = steadyStart(app),
            health = health.read()
        )
    }

    /** Keeps going when the person leaves the page. */
    fun start() { scope.launch { run(atNight = false) } }

    fun startSpeedTest() {
        scope.launch {
            exclusively {
                step("Testing your speed…")
                finish(false, listOf(tools.speed()?.let(TuneUpPlanner::speedText) ?: NO_SPEED) + tools.tips())
            }
        }
    }

    suspend fun run(atNight: Boolean) = exclusively {
        val lines = mutableListOf<String>()
        step("Cleaning up leftovers…")
        attempt { tools.clean() }?.let { lines += if (it >= 100_000) "Cleaned up ${size(it)}" else "Nothing left to clean up" }

        step("Updating plugins…")
        attempt { tools.updatePlugins() }?.let { if (it > 0) lines += "Updated $it plugin${if (it == 1) "" else "s"}" }

        step("Checking your add-ons…")
        attempt { tools.checkAddons() }?.let { answers ->
            val silent = answers.filterValues { !it }.keys
            when {
                answers.isEmpty() -> Unit
                silent.isEmpty() -> lines += if (answers.size == 1) "Your add-on is answering" else "All ${answers.size} add-ons are answering"
                // One bad connection would look like every add-on being broken.
                silent.size == answers.size -> lines += "No add-on answered. Your internet may have been down."
                else -> lines += "Not answering: ${silent.joinToString()}. Turn off any that stay this way, because they slow down finding sources."
            }
        }

        // At night the connection is quieter than when people watch, so a speed test would say too little.
        var mbps: Double? = null
        if (!atNight) {
            step("Testing your speed…")
            mbps = attempt { tools.speed() }
            lines += mbps?.let(TuneUpPlanner::speedText) ?: NO_SPEED
        }

        if (prefs.getBoolean(ADJUST, true)) {
            step("Adjusting playback…")
            attempt { adjust(mbps) }?.let { lines += it.ifEmpty { listOf("Playback settings already fit") } }
        }
        attempt { tools.tips() }?.let { lines += it }
        finish(atNight, lines)
    }

    private suspend fun adjust(mbps: Double?): List<String> {
        val before = setup()
        val plan = TuneUpPlanner.plan(before, health.read(), mbps, tools.smallMemory)
        if (plan.setup == before) return emptyList()
        apply(before, plan.setup)
        prefs.edit().putString(BEFORE, write(before)).putString(AFTER, write(plan.setup)).apply()
        health.clear()
        return plan.changes
    }

    /** Puts back what the last tune-up changed, except anything the person has changed since. */
    fun undo() {
        scope.launch {
            exclusively {
                val before = prefs.getString(BEFORE, null)?.let(::read) ?: return@exclusively
                val after = prefs.getString(AFTER, null)?.let(::read) ?: return@exclusively
                val now = setup()
                apply(now, PlaybackSetup(
                    if (now.bufferMb == after.bufferMb) before.bufferMb else now.bufferMb,
                    if (now.switchSources == after.switchSources) before.switchSources else now.switchSources,
                    if (now.steadyStart == after.steadyStart) before.steadyStart else now.steadyStart,
                    if (now.quality == after.quality) before.quality else now.quality
                ))
                prefs.edit().remove(BEFORE).remove(AFTER).apply()
                health.clear()
                finish(false, listOf("Put your earlier playback settings back"))
            }
        }
    }

    fun setAdjusts(on: Boolean) { prefs.edit().putBoolean(ADJUST, on).apply(); refresh() }
    fun setSteadyStart(on: Boolean) { prefs.edit().putBoolean(STEADY, on).apply(); refresh() }

    /** Null turns it off. */
    fun setNightHour(hour: Int?) {
        prefs.edit().apply { if (hour == null) remove(NIGHT) else putInt(NIGHT, hour) }.apply()
        NightTuneUpWorker.schedule(app, replace = true)
        refresh()
    }

    private suspend fun setup() = PlaybackSetup(
        settings.playbackBufferSizeMb.first(), settings.smartFailoverEnabled.first(), steadyStart(app), settings.defaultQuality.first()
    )

    private suspend fun apply(now: PlaybackSetup, next: PlaybackSetup) {
        if (next.bufferMb != now.bufferMb) settings.setPlaybackBufferSizeMb(next.bufferMb)
        if (next.switchSources != now.switchSources) settings.setSmartFailoverEnabled(next.switchSources)
        if (next.quality != now.quality) settings.setDefaultQuality(next.quality)
        if (next.steadyStart != now.steadyStart) prefs.edit().putBoolean(STEADY, next.steadyStart).apply()
    }

    private suspend fun exclusively(work: suspend () -> Unit) {
        if (!running.tryLock()) return
        try { work() } finally {
            _state.update { it.copy(step = null) }
            running.unlock()
        }
    }

    /** One failing part should not stop the rest. */
    private suspend fun <T> attempt(part: suspend () -> T): T? = try {
        withTimeoutOrNull(90_000) { part() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("TuneUp", "Part failed: ${e.javaClass.simpleName}")
        null
    }

    private fun step(text: String) = _state.update { it.copy(step = text) }

    private fun finish(atNight: Boolean, lines: List<String>) {
        val json = JSONObject().put("time", System.currentTimeMillis()).put("night", atNight).put("lines", JSONArray(lines))
        prefs.edit().putString(REPORT, json.toString()).apply()
        refresh()
    }

    private fun readReport(): TuneUpReport? = runCatching {
        val json = JSONObject(prefs.getString(REPORT, null) ?: return null)
        val lines = json.getJSONArray("lines")
        TuneUpReport(json.getLong("time"), json.getBoolean("night"), List(lines.length()) { lines.getString(it) })
    }.getOrNull()

    private fun write(s: PlaybackSetup) = "${s.bufferMb}|${s.switchSources}|${s.steadyStart}|${s.quality}"
    private fun read(text: String) = text.split('|', limit = 4).let { PlaybackSetup(it[0].toInt(), it[1].toBoolean(), it[2].toBoolean(), it[3]) }

    companion object {
        private const val REPORT = "report"
        private const val BEFORE = "before"
        private const val AFTER = "after"
        private const val ADJUST = "adjust"
        private const val STEADY = "steady_start"
        private const val NIGHT = "night_hour"
        private const val NO_SPEED = "The speed test couldn't be reached"

        private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("tune_up", Context.MODE_PRIVATE)
        fun steadyStart(context: Context) = prefs(context).getBoolean(STEADY, false)
        fun nightHour(context: Context): Int? = prefs(context).getInt(NIGHT, -1).takeIf { it in 0..23 }

        fun size(bytes: Long): String =
            if (bytes < 1_000_000_000) String.format(Locale.US, "%.1f MB", bytes / 1e6) else String.format(Locale.US, "%.2f GB", bytes / 1e9)

        @Volatile private var instance: TuneUp? = null
        fun getInstance(context: Context): TuneUp = instance ?: synchronized(this) {
            instance ?: TuneUp(context, DeviceTools(context.applicationContext)).also { instance = it }
        }
    }
}

private class DeviceTools(private val context: Context) : TuneUpTools {
    override val smallMemory: Boolean by lazy { DevicePerformanceProfile.detect(context).isLowRam }

    // Leaves posters and downloads alone: loading every poster again would make the app slower.
    override suspend fun clean(): Long =
        AppCacheManager.cleanP2pCacheIfIdle(context) + AppCacheManager.runAutomaticMaintenance(context, force = true).reclaimedBytes

    override suspend fun updatePlugins(): Int = PluginRepositoryService.getInstance(context).checkAndAutoUpdatePlugins(installNewFromRepos = false)

    override suspend fun checkAddons(): Map<String, Boolean> = coroutineScope {
        val addons = AddonRepository.getInstance(context)
        if (addons.uiState.value.addons.isEmpty()) addons.initialize()
        addons.uiState.value.addons.filter { it.enabled }
            .map { addon -> async { addon.displayTitle to (answers(addon.manifestUrl) || answers(addon.manifestUrl)) } }
            .awaitAll().toMap()
    }

    private suspend fun answers(url: String): Boolean = try {
        withTimeoutOrNull(12_000) { httpRequestRaw("GET", url, emptyMap(), "", followRedirects = true).status in 200..299 } ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    override suspend fun speed(): Double? = SpeedTest().run()

    override fun tips(): List<String> = buildList {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager?.getNetworkCapabilities(manager.activeNetwork)
        if (network?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
            @Suppress("DEPRECATION") // The replacement needs a newer Android than many TVs have.
            val wifi = context.getSystemService(WifiManager::class.java)?.connectionInfo
            TuneUpPlanner.connectionTip(network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET), wifi?.frequency, wifi?.rssi)?.let(::add)
        }
        val free = context.cacheDir.usableSpace
        if (free in 1 until 500_000_000) add("Only ${TuneUp.size(free)} of storage is free. Removing apps or downloads you don't use will help.")
    }
}

/** True while something is being streamed, when nothing should get in the way. */
internal fun isStreaming(): Boolean = PlaybackMeter.isWatching || P2pStreamingEngine.isStreamActive()
