package com.euthopiar.ui.sports

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/**
 * Client for the 2%TV Sports API. Provider credentials remain on the server;
 * the Android app only calls the public, rate-limited proxy.
 */
class ApiFootballClient(
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    fun liveFixtures(): List<TheSportsDbEvent> {
        val url = URL("$baseUrl/v1/football/live?timezone=${encode(java.time.ZoneId.systemDefault().id)}")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 10_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "2pct-tv-android")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = ByteArrayOutputStream()
            stream?.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_RESPONSE_BYTES) { "Sports live response was too large." }
                    bytes.write(buffer, 0, count)
                }
            }
            val body = bytes.toString(Charsets.UTF_8.name())
            if (code !in 200..299) {
                val message = runCatching { JSONObject(body).optString("message") }.getOrNull()
                throw IllegalStateException(
                    message?.takeIf { it.isNotBlank() }
                        ?: when (code) {
                            429 -> "Live scores are temporarily rate limited. Try again shortly."
                            503 -> "Live scores are not configured on the sports server yet."
                            else -> "Sports live service returned HTTP $code."
                        }
                )
            }
            return parseLiveFixtures(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        const val DEFAULT_BASE_URL = "https://sports-api-production-768c37e9.up.railway.app"
        private const val MAX_RESPONSE_BYTES = 1_500_000

        internal fun parseLiveFixtures(body: String): List<TheSportsDbEvent> {
            val fixtures = JSONObject(body).optJSONArray("data") ?: return emptyList()
            return buildList {
                for (index in 0 until fixtures.length()) {
                    val item = fixtures.optJSONObject(index) ?: continue
                    val fixture = item.optJSONObject("fixture") ?: continue
                    val id = fixture.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val teams = item.optJSONObject("teams") ?: JSONObject()
                    val goals = item.optJSONObject("goals") ?: JSONObject()
                    val league = item.optJSONObject("league") ?: JSONObject()
                    val status = fixture.optJSONObject("status") ?: JSONObject()
                    val dateTime = fixture.optString("date")
                    val date = dateTime.take(10).takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
                        ?: LocalDate.now().toString()
                    val time = Regex("""T(\\d{2}:\\d{2})""").find(dateTime)?.groupValues?.get(1)
                    val home = teams.optJSONObject("home")?.optString("name").orEmpty().ifBlank { "Home" }
                    val away = teams.optJSONObject("away")?.optString("name").orEmpty().ifBlank { "Away" }
                    add(
                        TheSportsDbEvent(
                            id = id,
                            name = "$home vs $away",
                            sport = "Soccer",
                            league = league.optString("name", "Football"),
                            homeTeam = home,
                            awayTeam = away,
                            homeScore = goals.opt("home")?.toString()?.takeIf { it != "null" },
                            awayScore = goals.opt("away")?.toString()?.takeIf { it != "null" },
                            date = date,
                            time = time,
                            status = status.optString("short").takeIf { it.isNotBlank() }
                                ?: status.optString("long").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    }
}
