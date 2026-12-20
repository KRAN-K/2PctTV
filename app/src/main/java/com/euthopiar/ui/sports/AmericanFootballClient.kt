package com.euthopiar.ui.sports

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Defensive adapter for ESPN public NFL and college-football scoreboards. */
class AmericanFootballClient {
    fun eventsForDate(date: LocalDate): List<TheSportsDbEvent> = fetch(date, false)
    fun liveEvents(): List<TheSportsDbEvent> = fetch(LocalDate.now(), true)

    private fun fetch(date: LocalDate, liveOnly: Boolean): List<TheSportsDbEvent> {
        val results = LEAGUES.map { (league, path) ->
            runCatching { fetchLeague(date, liveOnly, league, path) }
        }
        val successfulFeeds = results.mapNotNull { it.getOrNull() }
        if (successfulFeeds.isEmpty()) {
            val detail = results.mapNotNull { it.exceptionOrNull()?.message }.firstOrNull()
            throw IllegalStateException(
                detail?.let { "Football schedules are temporarily unavailable: $it" }
                    ?: "Football schedules are temporarily unavailable."
            )
        }
        // NFL and NCAA feeds are independent. A temporary failure from one must not
        // hide games returned successfully by the other.
        return successfulFeeds.flatten()
            .distinctBy { it.id }
            .sortedWith(compareBy<TheSportsDbEvent>({ it.date }, { it.time.orEmpty() }))
    }

    private fun fetchLeague(
        date: LocalDate,
        liveOnly: Boolean,
        league: String,
        path: String
    ): List<TheSportsDbEvent> {
        // ESPN indexes its scoreboard by provider date (UTC), while the app groups
        // events by the device's local calendar date. Query adjacent provider dates
        // as well, then retain only events that resolve to the requested local day.
        val zoneId = ZoneId.systemDefault()
        val offsetSeconds = zoneId.rules.getOffset(date.atStartOfDay(zoneId).toInstant()).totalSeconds
        val providerDates = when {
            offsetSeconds < 0 -> listOf(date, date.plusDays(1))
            offsetSeconds > 0 -> listOf(date.minusDays(1), date)
            else -> listOf(date)
        }
        val results = providerDates.map { providerDate ->
            runCatching {
                val dateParam = providerDate.format(DateTimeFormatter.BASIC_ISO_DATE)
                val connection = (URL("$BASE/$path/scoreboard?dates=$dateParam&limit=100").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 9000
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "2pct-tv-android")
                }
                try {
                    val code = connection.responseCode
                    require(code in 200..299) { "$league schedule returned HTTP $code." }
                    val output = java.io.ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_BYTES) { "$league schedule response was too large." }
                            output.write(buffer, 0, count)
                        }
                    }
                    parseScoreboard(
                        String(output.toByteArray(), Charsets.UTF_8),
                        league,
                        providerDate,
                        liveOnly,
                        zoneId
                    )
                } finally {
                    connection.disconnect()
                }
            }
        }
        val responses = results.mapNotNull { it.getOrNull() }
        if (responses.isEmpty()) {
            val detail = results.mapNotNull { it.exceptionOrNull()?.message }.firstOrNull()
            throw IllegalStateException(detail ?: "$league schedule is temporarily unavailable.")
        }
        return responses.flatten()
            .filter { it.date == date.toString() }
            .distinctBy { it.id }
    }

    companion object {
        private const val BASE = "https://site.api.espn.com/apis/site/v2/sports/football"
        private const val MAX_BYTES = 1_500_000
        private val LEAGUES = listOf("NFL" to "nfl", "NCAA Football" to "college-football")

        internal fun safeEspnEventUrl(event: JSONObject): String? {
            val links = event.optJSONArray("links") ?: return null
            for (index in 0 until links.length()) {
                val href = links.optJSONObject(index)?.optString("href").orEmpty()
                val uri = runCatching { URI(href) }.getOrNull() ?: continue
                val host = uri.host?.lowercase(Locale.US) ?: continue
                if (uri.scheme.equals("https", ignoreCase = true) &&
                    (host == "espn.com" || host == "www.espn.com") &&
                    !uri.rawPath.isNullOrBlank() && uri.userInfo == null
                ) return uri.toASCIIString()
            }
            return null
        }

        internal fun parseScoreboard(
            body: String,
            league: String,
            requestedDate: LocalDate,
            liveOnly: Boolean,
            zoneId: ZoneId
        ): List<TheSportsDbEvent> {
            val events = JSONObject(body).optJSONArray("events") ?: return emptyList()
            return buildList {
                for (i in 0 until events.length()) {
                    val event = events.optJSONObject(i) ?: continue
                    val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                    val status = competition.optJSONObject("status")?.optJSONObject("type") ?: JSONObject()
                    if (liveOnly && status.optString("state") != "in") continue
                    val teams = competition.optJSONArray("competitors") ?: continue
                    var home = "Home"
                    var away = "Away"
                    var homeScore: String? = null
                    var awayScore: String? = null
                    for (j in 0 until teams.length()) {
                        val team = teams.optJSONObject(j) ?: continue
                        val name = team.optJSONObject("team")?.optString("displayName").orEmpty()
                        val score = team.optString("score").takeIf { it.isNotBlank() && it != "null" }
                        if (team.optString("homeAway") == "home") {
                            home = name.ifBlank { home }
                            homeScore = score
                        } else {
                            away = name.ifBlank { away }
                            awayScore = score
                        }
                    }

                    val timestamp = event.optString("date")
                    val localDateTime = runCatching {
                        Instant.parse(timestamp).atZone(zoneId)
                    }.getOrNull()
                    // ESPN timestamps are UTC. Display the calendar date in the user's
                    // local timezone so late-night games don't appear under the wrong day.
                    val eventDate = localDateTime?.toLocalDate()?.toString()
                        ?: timestamp.take(10).takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
                        ?: requestedDate.toString()
                    val time = localDateTime?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                    val detail = status.optString("shortDetail").ifBlank {
                        status.optString("description").ifBlank { "Scheduled" }
                    }
                    // ESPN's in-game clock labels can be values like "2nd 4:25",
                    // which don't independently identify a live period. Preserve the
                    // clock while making the provider's authoritative state explicit
                    // for the favorite-alert transition detector.
                    val alertStatus = if (status.optString("state") == "in") {
                        "In Progress • $detail"
                    } else {
                        detail
                    }
                    val id = event.optString("id").takeIf { it.isNotBlank() } ?: continue
                    add(
                        TheSportsDbEvent(
                            id = id,
                            name = event.optString("name").ifBlank { "$away at $home" },
                            sport = "American Football",
                            league = league,
                            homeTeam = home,
                            awayTeam = away,
                            homeScore = homeScore,
                            awayScore = awayScore,
                            date = eventDate,
                            time = time,
                            status = alertStatus,
                            eventUrl = safeEspnEventUrl(event)
                        )
                    )
                }
            }
        }
    }
}
