package com.euthopiar.data.vpn

import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * A tiny web page on the home network that lets a phone send its VPN file to this TV. It runs only
 * while the setup screen is open, and only answers at an address with a random code in it.
 *
 * @param receive saves the file and returns a problem to show on the phone, or null when it worked.
 */
internal class PhoneImport(
    private val address: InetAddress,
    private val receive: (text: String, name: String?) -> String?
) : AutoCloseable {
    private val code = SecureRandom().let { random -> String(CharArray(8) { LETTERS[random.nextInt(LETTERS.length)] }) }
    private val server = ServerSocket()
    private val workers = Executors.newFixedThreadPool(4) { Thread(it, "vpn-phone-import").apply { isDaemon = true } }
    private val wrong = AtomicInteger()

    val url: String get() = "http://${address.hostAddress}:${server.localPort}/$code"

    fun start() {
        server.bind(InetSocketAddress(address, 0), 8)
        Thread({
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: continue
                runCatching { workers.execute { socket.use { runCatching { answer(it) } } } }.onFailure { socket.close() }
            }
        }, "vpn-phone-accept").apply { isDaemon = true }.start()
    }

    private fun answer(socket: Socket) {
        socket.soTimeout = 8_000
        val input = socket.getInputStream().buffered()
        val first = input.line().split(' ')
        var length = 0
        for (count in 0..60) {
            val header = input.line()
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        val path = first.getOrElse(1) { "" }
        if (path.substringBefore('?') != "/$code") {
            // Someone guessing, not the person holding the phone. Closed before answering, so no further guess gets in.
            if (path != "/favicon.ico" && wrong.incrementAndGet() >= 50) close()
            socket.reply("404 Not Found", "text/plain", "Scan the code on your TV again.")
            return
        }
        when (first[0]) {
            "GET" -> socket.reply("200 OK", "text/html", PAGE)
            "POST" -> {
                if (length !in 1..VpnConfig.MAX_CHARS) return socket.reply("400 Bad Request", "text/plain", "That is not a WireGuard file.")
                val body = ByteArray(length)
                var read = 0
                while (read < length) read += input.read(body, read, length - read).also { if (it < 0) return }
                val name = path.substringAfter("?name=", "").takeIf { it.isNotEmpty() }?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                val problem = receive(String(body), name)
                socket.reply(if (problem == null) "200 OK" else "400 Bad Request", "text/plain", problem ?: "Done. Look at your TV: press OK if it asks to allow the VPN.")
            }
            else -> socket.reply("405 Method Not Allowed", "text/plain", "")
        }
    }

    private fun InputStream.line(): String {
        val out = StringBuilder()
        while (out.length < 8_192) {
            val c = read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) out.append(c.toChar())
        }
        return out.toString()
    }

    private fun Socket.reply(status: String, type: String, body: String) {
        val bytes = body.toByteArray()
        val head = "HTTP/1.1 $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n"
        getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
    }

    override fun close() {
        runCatching { server.close() }
        workers.shutdown() // Lets the answer to the phone finish.
    }

    companion object {
        /** No letters that look alike, because the address can also be typed. */
        private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"

        /** This device's address at home, by cable or Wi-Fi. */
        fun homeAddress(): InetAddress? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.name.startsWith("tun") && !it.name.startsWith("rmnet") }
                .sortedByDescending { it.name.startsWith("eth") || it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()

        private val PAGE = """
<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>2%TV VPN</title>
<style>body{font:18px/1.45 system-ui,sans-serif;background:#0b0b0f;color:#fff;max-width:30rem;margin:auto;padding:2rem 1.25rem}h1{font-size:1.6rem}
button{font:600 18px system-ui,sans-serif;width:100%;padding:1rem;border:0;border-radius:2rem;background:#fff;color:#000;margin:.5rem 0}
textarea{width:100%;height:9rem;box-sizing:border-box;background:#17171d;color:#fff;border:1px solid #777;border-radius:.75rem;padding:.75rem;font:16px monospace}
summary{padding:1rem 0;color:#ccc}#m{min-height:3rem;font-weight:600}</style>
<h1>Send your VPN invite to the TV</h1><p>Choose the file you were sent. It ends in .conf. If you got text instead, paste it below.</p>
<button id="b">Choose VPN file</button><input id="f" type="file" hidden><p id="m" role="status"></p>
<details open><summary>Or paste the text</summary><textarea id="t" aria-label="WireGuard file text" autocapitalize="off" autocorrect="off" spellcheck="false"></textarea><button id="s">Send text</button></details>
<script>
const g=i=>document.getElementById(i),m=g('m');
async function send(body,name){m.textContent='Sending…';try{const r=await fetch(location.pathname+(name?'?name='+encodeURIComponent(name):''),{method:'POST',body});m.textContent=await r.text();if(r.ok)g('t').value=''}
catch(e){m.textContent='The TV did not answer. Keep its VPN screen open, and use the same Wi-Fi.'}}
g('b').onclick=()=>g('f').click();
g('f').onchange=()=>{const f=g('f').files[0];if(!f)return;if(f.size>65536)m.textContent='That is not a WireGuard file.';else send(f,f.name);g('f').value=''};
g('s').onclick=()=>{if(g('t').value.trim())send(g('t').value)};
</script></html>
""".trim()
    }
}
