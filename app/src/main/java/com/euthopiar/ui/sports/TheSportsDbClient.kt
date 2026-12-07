package com.euthopiar.ui.sports

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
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
    val status: String?
)

class TheSportsDbClient(
    private val apiKey: String = FREE_API_KEY
) {
    fun eventsForDate(date: String, sport: String? = null): List<TheSportsDbEvent> {
        require(date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Date must use YYYY-MM-DD." }
        val query = buildString {
            append("d=").append(encode(date))
            if (!sport.isNullOrBlank()) append("&s=").append(encode(sport))
        }
        val url = URL("$BASE_URL/eventsday.php?$query")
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
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(body.toByteArray(Charsets.UTF_8).size <= MAX_RESPONSE_BYTES) {
                "Sports provider response was too large."
            }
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
        private const val BASE_URL = "https://www.thesportsdb.com/api/v1/json/$FREE_API_KEY"
        private const val MAX_RESPONSE_BYTES = 1_500_000
    }
}
