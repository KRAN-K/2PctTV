package com.euthopiar.data.vpn

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where one location service places an internet address. */
data class VpnSpot(val city: String, val region: String, val country: String)

/**
 * How websites see this app: its internet address and where that address seems to be. Websites look
 * addresses up in services like these, which often differ, so two are asked.
 */
data class VpnPlace(val address: String, val spots: List<VpnSpot> = emptyList(), val provider: String = "") {
    private val cities = spots.filter { it.city.isNotEmpty() }.distinctBy { it.city.lowercase() to it.country }

    val disagree: Boolean get() = cities.size > 1
    val confirmed: Boolean get() = cities.size == 1 && spots.count { it.city.isNotEmpty() } > 1

    /** Such as "Denver, Colorado", or "Denver or Aurora, Colorado" when the services differ. Only the country when no city is known. */
    val town: String
        get() = when {
            cities.isEmpty() -> spots.firstOrNull()?.country.orEmpty()
            cities.map { it.region to it.country }.distinct().size == 1 ->
                listOf(cities.joinToString(" or ") { it.city }, cities[0].region).filter(String::isNotEmpty).distinct().joinToString(", ")
            else -> cities.joinToString(" or ") { spot ->
                val far = cities.any { it.country != spot.country }
                listOf(spot.city, if (far) spot.country else spot.region).filter(String::isNotEmpty).distinct().joinToString(", ")
            }
        }

    companion object {
        private const val KEEP = 3 * 60_000_000_000L
        @Volatile private var last: Triple<Boolean, Long, VpnPlace>? = null

        /** [find], but asks again only after a few minutes or once the VPN was switched. */
        suspend fun recent(connected: Boolean): VpnPlace? {
            last?.let { (then, at, place) -> if (then == connected && System.nanoTime() - at < KEEP) return place }
            return find()?.also { last = Triple(connected, System.nanoTime(), it) }
        }

        /** Null when it could not be found out. A new client each time, so that no older connection answers. */
        suspend fun find(
            first: String = "https://ipinfo.io/json",
            second: String = "https://ipwho.is/",
            spare: String = "https://speed.cloudflare.com/cdn-cgi/trace"
        ): VpnPlace? = withContext(Dispatchers.IO) {
            val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
            fun ask(url: String): String? = runCatching {
                client.newCall(Request.Builder().url(url).header("Cache-Control", "no-store").build()).execute().use {
                    if (it.isSuccessful) it.peekBody(16 * 1024).string() else null
                }
            }.getOrNull()
            try {
                val one = ask(first)?.let(::read)
                // Asked about the very address the first one saw, because some networks use several at once.
                val answers = listOfNotNull(one, ask(second + one?.address.orEmpty())?.let(::read))
                val address = answers.firstOrNull()?.address ?: return@withContext ask(spare)?.let(::readSpare)
                val same = answers.filter { it.address == address }
                VpnPlace(address, same.flatMap { it.spots }, same.last().provider.ifEmpty { same.first().provider })
            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        }

        private fun read(text: String): VpnPlace? = runCatching {
            val all = Json.parseToJsonElement(text) as JsonObject
            fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val address = all.text("ip").ifEmpty { return null }
            val spot = VpnSpot(all.text("city"), all.text("region"), country(all.text("country_code").ifEmpty { all.text("country") }))
            val provider = (all["connection"] as? JsonObject)?.text("isp") ?: all.text("org").replace(Regex("^AS[0-9]+ "), "")
            VpnPlace(address, listOf(spot).filter { it.city.isNotEmpty() || it.country.isNotEmpty() }, provider)
        }.getOrNull()

        /** Lines such as "ip=203.0.113.2" and "loc=US". */
        private fun readSpare(text: String): VpnPlace? {
            val lines = text.lines().associate { it.substringBefore('=') to it.substringAfter('=', "").trim() }
            val address = lines["ip"].orEmpty().ifEmpty { return null }
            return VpnPlace(address, listOf(VpnSpot("", "", country(lines["loc"].orEmpty()))).filter { it.country.isNotEmpty() })
        }

        private fun country(code: String) = if (code.length == 2) Locale("", code).getDisplayCountry(Locale.US) else code
    }
}
