package com.euthopiar.ui.sports
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Defensive adapter for ESPN public NFL and college-football scoreboards. */
class AmericanFootballClient {
    fun eventsForDate(date: LocalDate): List<TheSportsDbEvent> = fetch(date, false)
    fun liveEvents(): List<TheSportsDbEvent> = fetch(LocalDate.now(), true)

    private fun fetch(date: LocalDate, liveOnly: Boolean): List<TheSportsDbEvent> {
        val dateParam = date.format(DateTimeFormatter.BASIC_ISO_DATE)
        return LEAGUES.flatMap { (league, path) ->
            val connection = (URL("$BASE/$path/scoreboard?dates=$dateParam&limit=100").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 7000; readTimeout = 9000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "2pct-tv-android")
            }
            try {
                val code = connection.responseCode
                require(code in 200..299) { "American football schedule returned HTTP $code." }
                val output = java.io.ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8192); var total = 0
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        total += count; require(total <= MAX_BYTES) { "American football response was too large." }
                        output.write(buffer, 0, count)
                    }
                }
                val events = JSONObject(String(output.toByteArray(), Charsets.UTF_8)).optJSONArray("events") ?: return@flatMap emptyList()
                buildList {
                    for (i in 0 until events.length()) {
                        val event = events.optJSONObject(i) ?: continue
                        val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                        val status = competition.optJSONObject("status")?.optJSONObject("type") ?: JSONObject()
                        if (liveOnly && status.optString("state") != "in") continue
                        val teams = competition.optJSONArray("competitors") ?: continue
                        var home = "Home"; var away = "Away"; var homeScore: String? = null; var awayScore: String? = null
                        for (j in 0 until teams.length()) {
                            val team = teams.optJSONObject(j) ?: continue
                            val name = team.optJSONObject("team")?.optString("displayName").orEmpty()
                            val score = team.optString("score").takeIf { it.isNotBlank() && it != "null" }
                            if (team.optString("homeAway") == "home") { home = name.ifBlank { home }; homeScore = score }
                            else { away = name.ifBlank { away }; awayScore = score }
                        }
                        val timestamp = event.optString("date")
                        val eventDate = timestamp.take(10).takeIf { runCatching { LocalDate.parse(it) }.isSuccess } ?: date.toString()
                        val time = runCatching { java.time.Instant.parse(timestamp).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a")) }.getOrNull()
                        val detail = status.optString("shortDetail").ifBlank { status.optString("description").ifBlank { "Scheduled" } }
                        val id = event.optString("id").takeIf { it.isNotBlank() } ?: continue
                        add(TheSportsDbEvent(id, event.optString("name").ifBlank { "$away at $home" }, "American Football", league, home, away, homeScore, awayScore, eventDate, time, detail))
                    }
                }
            } finally { connection.disconnect() }
        }
    }

    companion object {
        private const val BASE = "https://site.api.espn.com/apis/site/v2/sports/football"
        private const val MAX_BYTES = 1_500_000
        private val LEAGUES = listOf("NFL" to "nfl", "NCAA Football" to "college-football")
    }
}