package com.euthopiar.data.vpn

import android.content.Context
import android.content.Intent
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress

internal data class VpnTraffic(val lastAnswerMillis: Long = 0L, val received: Long = 0L, val sent: Long = 0L)

/** The part that needs a real device, kept small so the rest can be tested without one. */
internal interface VpnDriver {
    /** Null once the person has allowed VPNs for this app, otherwise Android's question. */
    fun permission(): Intent?
    fun up(config: Config, onDropped: () -> Unit)
    fun down()
    fun traffic(): VpnTraffic
    /** WireGuard stays silent until there is something to send. */
    fun poke()
}

internal class WireGuardDriver(private val context: Context) : VpnDriver {
    private val backend by lazy { GoBackend(context) }
    @Volatile private var tunnel: AppTunnel? = null
    @Volatile private var target: InetAddress? = null
    @Volatile private var stoppedAt = 0L

    private class AppTunnel(val onDropped: () -> Unit) : Tunnel {
        @Volatile var closing = false
        override fun getName() = "2pcttv"
        override fun onStateChange(newState: Tunnel.State) {
            if (newState == Tunnel.State.DOWN && !closing) onDropped()
        }
    }

    override fun permission(): Intent? = GoBackend.VpnService.prepare(context)

    override fun up(config: Config, onDropped: () -> Unit) {
        // Android takes a moment to finish stopping the old service, which would take a new tunnel down with it.
        Thread.sleep((stoppedAt + 800 - System.currentTimeMillis()).coerceIn(0, 800))
        val next = AppTunnel(onDropped)
        try {
            backend.setState(next, Tunnel.State.UP, config)
            tunnel = next
            target = pokeTarget(config)
        } catch (e: BackendException) {
            throw VpnException(
                when (e.reason) {
                    BackendException.Reason.VPN_NOT_AUTHORIZED -> "Android needs your permission to use the VPN."
                    BackendException.Reason.DNS_RESOLUTION_FAILURE -> "The VPN server's address could not be found. Check your internet connection."
                    BackendException.Reason.UNABLE_TO_START_VPN -> "Android did not start the VPN. Try again."
                    else -> "The VPN could not start (${e.reason})."
                }
            )
        }
    }

    override fun down() {
        val old = tunnel ?: return
        old.closing = true
        tunnel = null
        backend.setState(old, Tunnel.State.DOWN, null)
        stoppedAt = System.currentTimeMillis()
    }

    override fun traffic(): VpnTraffic {
        val stats = backend.getStatistics(tunnel ?: return VpnTraffic())
        return VpnTraffic(
            lastAnswerMillis = stats.peers().maxOfOrNull { stats.peer(it)?.latestHandshakeEpochMillis ?: 0L } ?: 0L,
            received = stats.totalRx(),
            sent = stats.totalTx()
        )
    }

    override fun poke() {
        if (tunnel == null) return
        runCatching {
            DatagramSocket().use { it.send(DatagramPacket(ByteArray(1), 1, target ?: return, 9)) }
        }
    }

    companion object {
        /** An address the file sends through the tunnel. */
        fun pokeTarget(config: Config): InetAddress? {
            val route = config.peers.flatMap { it.allowedIps }.firstOrNull() ?: return null
            if (route.mask != 0) return route.address
            return InetAddress.getByName(if (route.address is Inet4Address) "1.1.1.1" else "2606:4700:4700::1111")
        }
    }
}
