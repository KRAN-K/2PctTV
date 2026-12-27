package com.euthopiar.data.vpn

import android.content.Context
import android.content.Intent
import com.euthopiar.core.network.VpnGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class VpnStatus { OFF, CONNECTING, CONNECTED, NO_ANSWER, FAILED }

data class VpnUiState(
    val hasConfig: Boolean = false,
    val name: String = "",
    val server: String = "",
    /** False when the file sends only some addresses through the VPN. */
    val coversEverything: Boolean = true,
    val status: VpnStatus = VpnStatus.OFF,
    val message: String? = null,
    val autoStart: Boolean = true,
    val blockWithoutVpn: Boolean = false,
    val received: Long = 0L,
    val sent: Long = 0L
) {
    val isOn: Boolean get() = status == VpnStatus.CONNECTING || status == VpnStatus.CONNECTED || status == VpnStatus.NO_ANSWER
}

/** Runs the VPN and tells [VpnGate] when the app may use the internet. Only this app uses the tunnel. */
class VpnManager internal constructor(
    context: Context,
    private val driver: VpnDriver,
    private val store: VpnStore,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val answerTimeout: Long = ANSWER_TIMEOUT,
    /** Told about problems with a start the person did not press a button for. */
    private val notify: (String) -> Unit = {},
    /** Applies the gate to what does not ask [VpnGate] itself: web pages and torrents. */
    private val onGate: (closed: Boolean) -> Unit = {}
) {
    private val packageName = context.packageName
    private val busy = Mutex()
    private var job: Job? = null
    @Volatile private var turnedOff = false
    private var silentChecks = 0

    private val _state = MutableStateFlow(
        VpnUiState(hasConfig = store.hasConfig, name = store.name, autoStart = store.autoStart, blockWithoutVpn = store.blockWithoutVpn)
    )
    val state: StateFlow<VpnUiState> = _state.asStateFlow()

    private val blocks: Boolean get() = store.hasConfig && store.blockWithoutVpn

    /** Call before anything in the app connects. Requests then wait for the VPN instead of going ahead without it. */
    fun prepareForLaunch() {
        VpnGate.install()
        if (!store.hasConfig) return
        if (store.autoStart) hold() else release()
    }

    /** Starts the VPN when the app opens, unless the person has switched it off since. */
    fun onAppOpened() {
        if (!store.hasConfig || !store.autoStart || turnedOff || _state.value.isOn) return
        if (driver.permission() != null) return fail("Android needs your permission again. Open Settings, then VPN, and turn it on.", quiet = false)
        start(quiet = false)
    }

    fun permission(): Intent? = driver.permission()

    fun connect() {
        turnedOff = false
        start(quiet = true)
    }

    fun disconnect() {
        turnedOff = true
        val running = job
        job = scope.launch {
            running?.cancel()
            running?.join()
            busy.withLock { runCatching { driver.down() } }
            _state.update { it.copy(status = VpnStatus.OFF, message = null, received = 0, sent = 0) }
            release()
        }
    }

    private fun start(quiet: Boolean) {
        val running = job
        hold()
        _state.update { it.copy(status = VpnStatus.CONNECTING, message = null) }
        job = scope.launch {
            running?.cancel()
            running?.join()
            try {
                val config = VpnConfig.parse(store.load(), packageName)
                _state.update { it.copy(server = VpnConfig.server(config), coversEverything = VpnConfig.coversEverything(config)) }
                val started = System.currentTimeMillis()
                busy.withLock {
                    driver.down()
                    driver.up(config, ::dropped)
                }
                hold()
                val answered = waitForAnswer(started)
                ensureActive() // Stopped or dropped meanwhile: the gate is no longer ours to open.
                if (answered) {
                    _state.update { it.copy(status = VpnStatus.CONNECTED, message = null) }
                    VpnGate.open()
                    onGate(false)
                } else if (blocks) {
                    // WireGuard keeps trying, and nothing can leave except through the tunnel.
                    _state.update { it.copy(status = VpnStatus.NO_ANSWER, message = OFFLINE) }
                    VpnGate.open()
                    onGate(false)
                    if (!quiet) notify(OFFLINE)
                } else {
                    busy.withLock { driver.down() }
                    fail("The VPN server did not answer, so 2%TV is using your normal connection.", quiet)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                busy.withLock { runCatching { driver.down() } }
                fail(e.message.takeIf { e is VpnException } ?: "The VPN could not start.", quiet)
            }
        }
    }

    private suspend fun waitForAnswer(since: Long): Boolean {
        val ends = System.currentTimeMillis() + answerTimeout
        while (System.currentTimeMillis() < ends) {
            driver.poke()
            if (driver.traffic().lastAnswerMillis >= since - 1000) return true
            delay(250)
        }
        return false
    }

    /** Android or another VPN app ended the tunnel. */
    private fun dropped() {
        job?.cancel()
        fail("The VPN was turned off by Android or another VPN app.", quiet = false)
    }

    private fun fail(message: String, quiet: Boolean) {
        val shown = if (blocks) "$message 2%TV has no internet until the VPN is on." else message
        _state.update { it.copy(status = VpnStatus.FAILED, message = shown) }
        release()
        if (!quiet) notify(shown)
    }

    private fun hold() = VpnGate.hold(answerTimeout + 5_000, if (blocks) VpnGate.State.CLOSED else VpnGate.State.OPEN)

    /** The VPN is not running: either refuse everything or carry on as normal. */
    private fun release() {
        if (blocks) VpnGate.close() else VpnGate.open()
        onGate(blocks)
    }

    /** Checks and saves a file. The old one stays if the new one is not usable. */
    suspend fun import(text: String, name: String?) = withContext(Dispatchers.IO) {
        val config = VpnConfig.parse(text, packageName)
        try {
            store.save(config.toWgQuickString())
        } catch (e: VpnException) {
            throw e
        } catch (_: Exception) {
            throw VpnException("The VPN file could not be saved safely on this device.")
        }
        store.name = name?.substringAfterLast('/')?.removeSuffix(".conf")?.trim()?.take(60)?.ifBlank { null } ?: "WireGuard"
        val everything = VpnConfig.coversEverything(config)
        if (!everything) store.blockWithoutVpn = false
        _state.update {
            it.copy(
                hasConfig = true, name = store.name, server = VpnConfig.server(config), coversEverything = everything,
                autoStart = store.autoStart, blockWithoutVpn = store.blockWithoutVpn
            )
        }
    }

    suspend fun remove() {
        disconnect()
        job?.join()
        withContext(Dispatchers.IO) { store.clear() }
        turnedOff = false
        _state.value = VpnUiState(autoStart = store.autoStart)
        release()
    }

    /** Shows the saved file's details without connecting. */
    suspend fun loadDetails() = withContext(Dispatchers.IO) {
        if (!store.hasConfig || _state.value.server.isNotEmpty()) return@withContext
        try {
            val config = VpnConfig.parse(store.load(), packageName)
            _state.update { it.copy(server = VpnConfig.server(config), coversEverything = VpnConfig.coversEverything(config)) }
        } catch (e: VpnException) {
            _state.update { it.copy(status = VpnStatus.FAILED, message = e.message) }
        }
    }

    fun setAutoStart(on: Boolean) {
        store.autoStart = on
        _state.update { it.copy(autoStart = on) }
    }

    fun setBlockWithoutVpn(on: Boolean) {
        store.blockWithoutVpn = on
        _state.update { it.copy(blockWithoutVpn = on) }
        if (!_state.value.isOn) release()
    }

    /** Refreshes the figures while the VPN page is open. */
    suspend fun refreshTraffic() = withContext(Dispatchers.IO) {
        val status = _state.value.status
        if (status != VpnStatus.CONNECTED && status != VpnStatus.NO_ANSWER) return@withContext
        val now = runCatching { driver.traffic() }.getOrNull() ?: return@withContext
        // WireGuard renews its session every two minutes while in use, and gives up after three.
        // An idle tunnel is silent too, so it gets a few chances to answer first.
        val recent = System.currentTimeMillis() - now.lastAnswerMillis < SILENT_AFTER
        if (recent) silentChecks = 0 else { silentChecks++; driver.poke() }
        val answering = recent || (status == VpnStatus.CONNECTED && silentChecks < 6)
        _state.update {
            if (it.status != status) return@update it
            it.copy(
                received = now.received, sent = now.sent,
                status = if (answering) VpnStatus.CONNECTED else VpnStatus.NO_ANSWER, message = if (answering) null else OFFLINE
            )
        }
    }

    companion object {
        private const val ANSWER_TIMEOUT = 12_000L
        private const val SILENT_AFTER = 180_000L
        private const val OFFLINE = "The VPN server is not answering. 2%TV has no internet until it does, or until you turn the VPN off."

        @Volatile private var instance: VpnManager? = null

        fun getInstance(context: Context): VpnManager = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                VpnManager(app, WireGuardDriver(app), VpnStore(app), notify = { VpnSideEffects.toast(app, it) }, onGate = { VpnSideEffects.gate(app, it) })
                    .also { instance = it }
            }
        }
    }
}
