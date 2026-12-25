package com.euthopiar.ui.sports

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    val eventUrl: String? = null,
    /** Kickoff instant, when the provider supplies one. Used for ordering. */
    val startEpochMillis: Long? = null,
    /** True when [id] is an ESPN ID, which TheSportsDB lookups cannot resolve. */
    val fromEspn: Boolean = false,
    val homeBadge: SportsTeamBadge? = null,
    val awayBadge: SportsTeamBadge? = null,
    /** Who officially carries the game in the US, national coverage first. */
    val broadcasts: List<SportsBroadcast> = emptyList()
)

/** How a team looks on a scoreboard. Colors are six-digit hex without a leading "#". */
data class SportsTeamBadge(
    val abbreviation: String?,
    val shortName: String?,
    val logoUrl: String?,
    val color: String?,
    val alternateColor: String?
)

/** Converts TheSportsDB's UTC date and time ("2026-12-26", "01:15:00") to [zone]. */
internal fun TheSportsDbEvent.inZone(zone: ZoneId): TheSportsDbEvent {
    val start: Instant = runCatching {
        LocalDateTime.parse("${date}T${time.orEmpty().take(8)}").toInstant(ZoneOffset.UTC)
    }.getOrNull() ?: return this
    val local = start.atZone(zone)
    return copy(
        date = local.toLocalDate().toString(),
        time = local.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)),
        startEpochMillis = start.toEpochMilli()
    )
}

class TheSportsDbClient(
    private val apiKey: String = FREE_API_KEY
) {
    /** Games on [date] in the device's time zone. TheSportsDB files events under their UTC date. */
    fun eventsForLocalDate(
        date: LocalDate,
        sport: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TheSportsDbEvent> {
        val start = date.atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDate()
        val end = date.plusDays(1).atStartOfDay(zone).minusSeconds(1)
            .withZoneSameInstant(ZoneOffset.UTC).toLocalDate()
        val results = listOf(start, end).distinct().map { day ->
            runCatching { eventsForDate(day.toString(), sport) }
        }
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
        return results.flatMap { it.getOrDefault(emptyList()) }
            .map { it.inZone(zone) }
            .filter { it.date == date.toString() }
            .distinctBy { it.id }
            .sortedWith(compareBy(nullsLast()) { it.startEpochMillis })
    }

    private fun eventsForDate(date: String, sport: String?): List<TheSportsDbEvent> {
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
