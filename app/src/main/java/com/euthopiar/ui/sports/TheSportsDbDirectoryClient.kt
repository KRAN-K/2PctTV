package com.euthopiar.ui.sports

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.ZoneId

data class SportsTeam(
    val id: String,
    val name: String,
    val sport: String,
    val league: String,
    val country: String,
    val badgeUrl: String?,
    val abbreviation: String = ""
)

data class SportsTeamProfile(
    val id: String,
    val name: String,
    val description: String,
    val formed: String,
    val stadium: String,
    val location: String,
    val league: String,
    val website: String?,
    val badgeUrl: String?,
    val sport: String = "",
    val record: String = ""
)

data class SportsPlayer(
    val id: String,
    val name: String,
    val position: String,
    val nationality: String,
    val number: String
)

data class SportsPlayerProfile(
    val id: String,
    val name: String,
    val team: String,
    val sport: String,
    val position: String,
    val nationality: String,
    val number: String,
    val dateBorn: String,
    val birthLocation: String,
    val height: String,
    val weight: String,
    val description: String,
    val thumbUrl: String?,
    val cutoutUrl: String?
)
data class SportsStanding(
    val rank: String,
    val team: String,
    val played: String,
    val wins: String,
    val draws: String,
    val losses: String,
    val goalsFor: String,
    val goalsAgainst: String,
    val goalDifference: String,
    val points: String
)

data class SportsEventDetails(
    val id: String,
    val name: String,
    val sport: String,
    val league: String,
    val season: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: String?,
    val awayScore: String?,
    val date: String,
    val time: String?,
    val status: String?,
    val venue: String,
    val location: String,
    val description: String,
    val thumbnailUrl: String?,
    val posterUrl: String?,
    val videoUrl: String?
)

/** Read-only directory endpoints from TheSportsDB's documented free v1 API. */
class TheSportsDbDirectoryClient(
    private val apiKey: String = "123"
) {
    fun searchTeams(query: String): List<SportsTeam> {
        val cleaned = query.trim()
        require(cleaned.length in 2..80) { "Enter at least 2 characters to search for a team." }
        val json = getJson("searchteams.php", "t" to cleaned)
        val teams = json.optJSONArray("teams") ?: return emptyList()
        return buildList {
            for (i in 0 until teams.length()) {
                val item = teams.optJSONObject(i) ?: continue
                val id = item.value("idTeam") ?: continue
                val name = item.value("strTeam") ?: continue
                add(
                    SportsTeam(
                        id = id,
                        name = name,
                        sport = item.value("strSport").orEmpty(),
                        league = item.value("strLeague").orEmpty(),
                        country = item.value("strCountry").orEmpty(),
                        badgeUrl = item.value("strBadge")?.takeIf { it.startsWith("https://", true) }
                    )
                )
            }
        }
    }

    fun teamDetails(teamId: String): SportsTeamProfile? {
        require(teamId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) { "Invalid team ID." }
        val item = getJson("lookupteam.php", "id" to teamId).optJSONArray("teams")
            ?.optJSONObject(0) ?: return null
        val website = item.value("strWebsite")?.let { value ->
            when {
                value.startsWith("https://", true) -> value
                value.startsWith("http://", true) -> "https://${value.removePrefix("http://")}"
                else -> null
            }
        }
        return SportsTeamProfile(
            id = item.value("idTeam") ?: teamId,
            name = item.value("strTeam") ?: "Unknown team",
            description = item.value("strDescriptionEN").orEmpty(),
            formed = item.value("intFormedYear").orEmpty(),
            stadium = item.value("strStadium").orEmpty(),
            location = listOfNotNull(item.value("strStadiumLocation"), item.value("strCountry"))
                .filter { it.isNotBlank() }.joinToString(", "),
            league = item.value("strLeague").orEmpty(),
            website = website,
            badgeUrl = item.value("strBadge")?.takeIf { it.startsWith("https://", true) },
            sport = item.value("strSport").orEmpty()
        )
    }

    fun teamRoster(teamId: String): List<SportsPlayer> {
        require(teamId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) { "Invalid team ID." }
        val players = getJson("lookup_all_players.php", "id" to teamId).optJSONArray("player")
            ?: return emptyList()
        return buildList {
            for (i in 0 until players.length()) {
                val item = players.optJSONObject(i) ?: continue
                val id = item.value("idPlayer") ?: continue
                val name = item.value("strPlayer") ?: continue
                add(SportsPlayer(
                    id = id,
                    name = name,
                    position = item.value("strPosition").orEmpty(),
                    nationality = item.value("strNationality").orEmpty(),
                    number = item.value("strNumber").orEmpty()
                ))
            }
        }
    }

    /** Loads a single player profile only after a roster entry is selected. */
    fun playerDetails(playerId: String): SportsPlayerProfile? {
        require(playerId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) { "Invalid player ID." }
        val item = getJson("lookupplayer.php", "id" to playerId).optJSONArray("players")
            ?.optJSONObject(0) ?: return null
        return SportsPlayerProfile(
            id = item.value("idPlayer") ?: playerId,
            name = item.value("strPlayer") ?: "Unknown player",
            team = item.value("strTeam").orEmpty(),
            sport = item.value("strSport").orEmpty(),
            position = item.value("strPosition").orEmpty(),
            nationality = item.value("strNationality").orEmpty(),
            number = item.value("strNumber").orEmpty(),
            dateBorn = item.value("dateBorn").orEmpty(),
            birthLocation = item.value("strBirthLocation").orEmpty(),
            height = item.value("strHeight").orEmpty(),
            weight = item.value("strWeight").orEmpty(),
            description = item.value("strDescriptionEN").orEmpty(),
            thumbUrl = item.value("strThumb")?.takeIf { it.startsWith("https://", true) },
            cutoutUrl = item.value("strCutout")?.takeIf { it.startsWith("https://", true) }
        )
    }
    /** Recent and upcoming fixtures for a team, using documented v1 endpoints. */
    fun teamEvents(teamId: String, upcoming: Boolean): List<TheSportsDbEvent> {
        require(teamId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) { "Invalid team ID." }
        val endpoint = if (upcoming) "eventsnext.php" else "eventslast.php"
        val events = getJson(endpoint, "id" to teamId).optJSONArray("events") ?: return emptyList()
        return buildList {
            for (index in 0 until events.length()) {
                val item = events.optJSONObject(index) ?: continue
                val id = item.value("idEvent") ?: continue
                add(
                    TheSportsDbEvent(
                        id = id,
                        name = item.value("strEvent") ?: "Event",
                        sport = item.value("strSport").orEmpty(),
                        league = item.value("strLeague").orEmpty(),
                        homeTeam = item.value("strHomeTeam") ?: "TBD",
                        awayTeam = item.value("strAwayTeam") ?: "TBD",
                        homeScore = item.value("intHomeScore"),
                        awayScore = item.value("intAwayScore"),
                        date = item.value("dateEvent").orEmpty(),
                        time = item.value("strTime"),
                        status = item.value("strStatus")
                    ).inZone(ZoneId.systemDefault())
                )
            }
        }
    }

    /** Loads one event's extended information only when a user opens its details. */
    fun eventDetails(eventId: String): SportsEventDetails? {
        require(eventId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) { "Invalid event ID." }
        val item = getJson("lookupevent.php", "id" to eventId).optJSONArray("events")
            ?.optJSONObject(0) ?: return null
        fun secureUrl(key: String): String? =
            item.value(key)?.takeIf { it.startsWith("https://", true) }
        return SportsEventDetails(
            id = item.value("idEvent") ?: eventId,
            name = item.value("strEvent") ?: "Event",
            sport = item.value("strSport").orEmpty(),
            league = item.value("strLeague").orEmpty(),
            season = item.value("strSeason").orEmpty(),
            homeTeam = item.value("strHomeTeam").orEmpty(),
            awayTeam = item.value("strAwayTeam").orEmpty(),
            homeScore = item.value("intHomeScore"),
            awayScore = item.value("intAwayScore"),
            date = item.value("dateEvent").orEmpty(),
            time = item.value("strTime"),
            status = item.value("strStatus"),
            venue = item.value("strVenue").orEmpty(),
            location = listOfNotNull(item.value("strCity"), item.value("strCountry"))
                .filter { it.isNotBlank() }.joinToString(", "),
            description = item.value("strDescriptionEN").orEmpty(),
            thumbnailUrl = secureUrl("strThumb"),
            posterUrl = secureUrl("strPoster"),
            videoUrl = secureUrl("strVideo")
        )
    }

    fun leagueTable(leagueId: String): List<SportsStanding> {
        require(leagueId.matches(Regex("\\d{1,12}"))) { "League ID must contain digits only." }
        val json = getJson("lookuptable.php", "l" to leagueId)
        val table = json.optJSONArray("table") ?: return emptyList()
        return buildList {
            for (i in 0 until table.length()) {
                val item = table.optJSONObject(i) ?: continue
                add(
                    SportsStanding(
                        rank = item.value("intRank") ?: (i + 1).toString(),
                        team = item.value("strTeam") ?: "Unknown team",
                        played = item.value("intPlayed").orEmpty(),
                        wins = item.value("intWin").orEmpty(),
                        draws = item.value("intDraw").orEmpty(),
                        losses = item.value("intLoss").orEmpty(),
                        goalsFor = item.value("intGoalsFor").orEmpty(),
                        goalsAgainst = item.value("intGoalsAgainst").orEmpty(),
                        goalDifference = item.value("intGoalDifference").orEmpty(),
                        points = item.value("intPoints").orEmpty()
                    )
                )
            }
        }
    }

    private fun getJson(endpoint: String, vararg parameters: Pair<String, String>): JSONObject {
        require(apiKey.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "Invalid sports provider key." }
        val query = parameters.joinToString("&") { (key, value) ->
            "$key=${URLEncoder.encode(value, Charsets.UTF_8.name())}"
        }
        val connection = (URL("$BASE_URL/$apiKey/$endpoint?$query").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Euthopiar-Sports/1.0")
        }
        try {
            val code = connection.responseCode
            require(code in 200..299) {
                when (code) {
                    429 -> "Sports provider rate limit reached. Please wait a minute and retry."
                    else -> "Sports provider returned HTTP $code."
                }
            }
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_RESPONSE_BYTES) { "Sports provider response was too large." }
                    output.write(buffer, 0, count)
                }
            }
            return JSONObject(output.toString(Charsets.UTF_8.name()))
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.value(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    companion object {
        private const val BASE_URL = "https://www.thesportsdb.com/api/v1/json"
        private const val MAX_RESPONSE_BYTES = 1_000_000
    }
}
