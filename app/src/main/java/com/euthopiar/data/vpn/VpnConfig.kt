package com.euthopiar.data.vpn

import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import java.io.BufferedReader
import java.io.StringReader

/** A problem to show to the person as it is. */
class VpnException(message: String) : Exception(message)

/** Reads WireGuard files and limits the tunnel to this app. */
internal object VpnConfig {
    const val MAX_CHARS = 64 * 1024

    /** Settings that only the wg-quick command on computers understands. */
    private val computerOnly = Regex("^(PreUp|PostUp|PreDown|PostDown|Table|SaveConfig|FwMark)\\s*=.*", RegexOption.IGNORE_CASE)
    private val lineStart = Regex(
        "\\s+(?=\\[(Interface|Peer)]|(PrivateKey|Address|DNS|MTU|ListenPort|PublicKey|PresharedKey|AllowedIPs|Endpoint|PersistentKeepalive)\\s*=)",
        RegexOption.IGNORE_CASE
    )

    fun parse(text: String, packageName: String): Config {
        if (text.length > MAX_CHARS) throw VpnException("That file is too large to be a WireGuard file.")
        var clean = text.removePrefix("\uFEFF").trim()
        if (!clean.contains("[Interface]", ignoreCase = true)) throw VpnException("That is not a WireGuard file. It should start with [Interface].")
        // TV keyboards and some chat apps paste everything on one line.
        if (!clean.contains('\n')) clean = clean.replace(lineStart, "\n")
        val lines = clean.lines().filterNot { computerOnly.matches(it.trim()) }.joinToString("\n")
        val parsed = try {
            Config.parse(BufferedReader(StringReader(lines)))
        } catch (e: BadConfigException) {
            throw VpnException(explain(e))
        }
        if (parsed.peers.none { it.endpoint.isPresent }) throw VpnException("That file has no server address (Endpoint).")
        if (parsed.`interface`.addresses.isEmpty()) throw VpnException("That file has no Address line.")
        return onlyThisApp(parsed, packageName)
    }

    private fun onlyThisApp(config: Config, packageName: String): Config {
        val from = config.`interface`
        val inside = Interface.Builder()
            .setKeyPair(from.keyPair)
            .addAddresses(from.addresses)
            .addDnsServers(from.dnsServers)
            .addDnsSearchDomains(from.dnsSearchDomains)
            .includeApplication(packageName)
        if (from.mtu.isPresent) inside.setMtu(from.mtu.get())
        if (from.listenPort.isPresent) inside.setListenPort(from.listenPort.get())
        return Config.Builder().setInterface(inside.build()).addPeers(config.peers).build()
    }

    private fun explain(error: BadConfigException): String {
        val where = error.location.getName().ifBlank { error.section.getName() }
        return when (error.reason) {
            BadConfigException.Reason.INVALID_KEY -> "The $where in that file is not a valid key. Download the file again."
            BadConfigException.Reason.MISSING_SECTION, BadConfigException.Reason.MISSING_ATTRIBUTE -> "That file is incomplete: $where is missing."
            BadConfigException.Reason.UNKNOWN_ATTRIBUTE, BadConfigException.Reason.UNKNOWN_SECTION -> "That file has a setting 2%TV does not know: ${error.text ?: where}"
            else -> "The $where in that file could not be read."
        }
    }

    /**
     * Whether everything the app sends goes through the tunnel. The library only blocks the other
     * address family when there is a single peer, so several peers must cover both.
     */
    fun coversEverything(config: Config): Boolean {
        val routes = config.peers.flatMap(Peer::getAllowedIps).filter { it.mask == 0 }
        val v4 = routes.any { it.address is java.net.Inet4Address }
        val v6 = routes.any { it.address is java.net.Inet6Address }
        return v4 && (v6 || config.peers.size == 1)
    }

    fun server(config: Config): String = config.peers.firstNotNullOf { it.endpoint.orElse(null) }.host
}
