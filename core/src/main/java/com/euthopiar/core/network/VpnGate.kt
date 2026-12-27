package com.euthopiar.core.network

import android.os.Looper
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Holds back the app's own connections while the VPN is starting, and refuses them while the VPN is
 * off if the person asked for that. OkHttp and HttpURLConnection both ask the default
 * [ProxySelector] before every connection, so one selector covers every client in the app.
 */
object VpnGate {
    enum class State { OPEN, WAITING, CLOSED }

    /** Nothing listens here, so a refused request fails at once instead of leaving the device. */
    private val nowhere = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", 1)))
    private val direct = listOf(Proxy.NO_PROXY)
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var current = State.OPEN
    private var waitEnds = 0L
    private var afterWait = State.OPEN

    val state: State get() = lock.withLock { settled() }

    fun open() = change(State.OPEN)
    fun close() = change(State.CLOSED)

    /** Requests pause for up to [millis]. If nothing is decided by then, [otherwise] applies. */
    fun hold(millis: Long, otherwise: State) = change(State.WAITING, now() + millis, otherwise)

    private fun change(state: State, ends: Long = 0L, otherwise: State = State.OPEN) = lock.withLock {
        current = state
        waitEnds = ends
        afterWait = otherwise
        changed.signalAll()
    }

    private fun now() = System.nanoTime() / 1_000_000

    private fun settled(): State {
        if (current == State.WAITING && now() >= waitEnds) current = afterWait
        return current
    }

    /** Waits for a decision and says whether connections are allowed. Never blocks the main thread. */
    fun awaitOpen(): Boolean = lock.withLock {
        while (settled() == State.WAITING) {
            if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) return false
            changed.await((waitEnds - now()).coerceAtLeast(1), TimeUnit.MILLISECONDS)
        }
        current == State.OPEN
    }

    fun install() {
        val before = ProxySelector.getDefault()
        if (before is Selector) return
        ProxySelector.setDefault(Selector(before))
    }

    internal class Selector(private val normal: ProxySelector?) : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val host = uri?.host?.removeSurrounding("[", "]")?.lowercase()
            // The app's own player and torrent servers run on this device.
            if (host == "localhost" || host == "::1" || host?.startsWith("127.") == true) return direct
            if (!awaitOpen()) return nowhere
            return normal?.select(uri) ?: direct
        }

        override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) {
            if (address != nowhere[0].address()) normal?.connectFailed(uri, address, error)
        }
    }
}
