package com.euthopiar.data.vpn

import com.wireguard.crypto.KeyPair
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Sets up the VPN from a short code. The Pi script in vpn-pi answers. The code is checked there and is
 * not part of this app, and the private key is made here and never sent.
 */
internal class VpnJoin(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .build(),
    private val port: Int = PORT
) {
    /** @return the text of a WireGuard file for this device. */
    suspend fun join(home: String, code: String, device: String): String = withContext(Dispatchers.IO) {
        val host = host(home)
        val digits = code.filterNot(Char::isWhitespace)
        if (!digits.matches(Regex("[0-9]{4,12}"))) throw VpnException("The code is 4 to 12 digits.")
        val keys = KeyPair()
        val body = "$digits ${keys.publicKey.toBase64()} ${deviceName(device)}".toRequestBody()
        val (status, text) = try {
            client.newCall(Request.Builder().url("https://$host:$port/join").post(body).build()).execute().use {
                it.code to it.peekBody(8 * 1024).string()
            }
        } catch (_: IOException) {
            throw VpnException("$host did not answer. Check the home name and your internet. In the home where the VPN runs, try mobile data instead of Wi-Fi.")
        }
        when (status) {
            200 -> Unit
            403 -> throw VpnException("That code is not right.")
            409 -> throw VpnException("This VPN is full. Ask its owner to remove a device.")
            429 -> throw VpnException("Too many wrong codes, so joining is locked for up to a day. The VPN's owner can unlock it.")
            else -> throw VpnException("The VPN could not add this device. Try again.")
        }
        val start = "[Interface]\n"
        if (!text.startsWith(start) || "PrivateKey" in text) throw VpnException("The VPN could not add this device. Try again.")
        start + "PrivateKey = ${keys.privateKey.toBase64()}\n" + text.removePrefix(start)
    }

    companion object {
        /** Filled in on the VPN page. It is only an address: joining also needs the code. */
        const val HOME = "whiteshouse"
        const val PORT = 51821

        fun host(home: String): String {
            val name = home.trim().lowercase().removePrefix("https://").trimEnd('/')
            if (!name.matches(Regex("[a-z0-9]([a-z0-9.-]{0,200}[a-z0-9])?"))) throw VpnException("Type the home name, such as $HOME.")
            return if ('.' in name) name else "$name.duckdns.org"
        }

        fun deviceName(model: String): String =
            model.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(20).trim('-').ifEmpty { "device" }
    }
}
