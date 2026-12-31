package com.euthopiar.data.vpn

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** How websites see this app: its internet address and roughly where that address is. */
data class VpnPlace(val address: String, val where: String) {
    override fun toString() = if (where.isEmpty()) address else "$address · $where"

    companion object {
        /** Cloudflare's speed test, which the app uses already, tells every visitor this. */
        private const val SITE = "https://speed.cloudflare.com"

        /** Null when it could not be found out. A new client each time, so that no older connection answers. */
        suspend fun find(site: String = SITE): VpnPlace? = withContext(Dispatchers.IO) {
            runCatching {
                val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
                try {
                    fun ask(path: String) = client.newCall(Request.Builder().url(site + path).header("Cache-Control", "no-store").build()).execute()
                    val (address, city, country) = ask("/__down?bytes=0").use { answer ->
                        listOf("ip", "city", "country").map { answer.header("cf-meta-$it").orEmpty().trim() }
                    }
                    if (address.isEmpty()) return@runCatching null
                    // The country is not always in there. This page has it.
                    val code = country.ifEmpty {
                        runCatching { ask("/cdn-cgi/trace").use { it.peekBody(4096).string() } }.getOrDefault("")
                            .lines().firstOrNull { it.startsWith("loc=") }?.removePrefix("loc=").orEmpty()
                    }
                    VpnPlace(address, listOf(city, Locale("", code).getDisplayCountry(Locale.US)).filter(String::isNotBlank).joinToString(", "))
                } finally {
                    client.connectionPool.evictAll()
                    client.dispatcher.executorService.shutdown()
                }
            }.getOrNull()
        }
    }
}
