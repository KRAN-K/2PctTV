package com.euthopiar.ui.sports

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.net.URLEncoder

/**
 * Public TheSportsDB v1 adapter. Uses only documented free endpoints.
 * The shared key is public by design; never put a private provider key in the APK.
 */
data class TheSportsDbEvent(
    val id: String,
    val name: String,
    val sport: String,
    val league: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: String?,
    val awayScore: String?,
    val date: String,
    val time: String?,
    val status: String?,
    val eventUrl: String? = null
)

class TheSportsDbClient(
    private val apiKey: String = FREE_API_KEY
) {
    fun eventsForDate(date: String, sport: String? = null): List<TheSportsDbEvent> {
        require(runCatching { LocalDate.parse(date) }.isSuccess) { "Date must use YYYY-MM-DD." }
        require(apiKey.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "Invalid sports provider key." }
        require(sport == null || sport.length <= 60) { "Sport filter is too long." }
        val query = buildString {
            append("d=").append(encode(date))
            if (!sport.isNullOrBlank()) append("&s=").append(encode(sport))
        }
        val url = URL("$BASE_URL/$apiKey/eventsday.php?$query")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Euthopiar-Sports/1.0")
        }
        try {
            val code = connection.responseCode
            require(code in 200..299) { "Sports provider returned HTTP $code." }
            val bodyBytes = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_RESPONSE_BYTES) { "Sports provider response was too large." }
                    bodyBytes.write(buffer, 0, count)
                }
            }
            val body = bodyBytes.toString(Charsets.UTF_8.name())
            val events = JSONObject(body).optJSONArray("events") ?: return emptyList()
            return buildList {
                for (index in 0 until events.length()) {
                    val item = events.optJSONObject(index) ?: continue
                    val id = item.optString("idEvent").takeIf { it.isNotBlank() } ?: continue
                    add(
                        TheSportsDbEvent(
                            id = id,
                            name = item.optString("strEvent", "Event"),
                            sport = item.optString("strSport", ""),
                            league = item.optString("strLeague", ""),
                            homeTeam = item.optString("strHomeTeam", "TBD"),
                            awayTeam = item.optString("strAwayTeam", "TBD"),
                            homeScore = item.optString("intHomeScore").takeIf { it.isNotBlank() && it != "null" },
                            awayScore = item.optString("intAwayScore").takeIf { it.isNotBlank() && it != "null" },
                            date = item.optString("dateEvent", date),
                            time = item.optString("strTime").takeIf { it.isNotBlank() && it != "null" },
                            status = item.optString("strStatus").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        const val PROVIDER_NAME = "TheSportsDB"
        private const val FREE_API_KEY = "123"
        private const val BASE_URL = "https://www.thesportsdb.com/api/v1/json"
        private const val MAX_RESPONSE_BYTES = 1_500_000
    }
}
