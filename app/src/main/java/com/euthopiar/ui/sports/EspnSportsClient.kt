package com.euthopiar.ui.sports

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/** One ESPN league feed. [key] is part of saved team IDs, so never change an existing value. */
internal enum class EspnLeague(
    val key: String,
    val sport: String,
    val label: String,
    val path: String,
    val scoreboardQuery: String = "",
    /** False for feeds that only exist to list teams because a combined scoreboard covers them. */
    val hasScoreboard: Boolean = true,
    val hasTeams: Boolean = true
) {
    NFL("nfl", "American Football", "NFL", "football/nfl"),
    NCAA_FOOTBALL("ncaaf", "American Football", "NCAA Football", "football/college-football"),
    NBA("nba", "Basketball", "NBA", "basketball/nba"),
    WNBA("wnba", "Basketball", "WNBA", "basketball/wnba"),
    NCAA_BASKETBALL("ncaab", "Basketball", "NCAA Basketball", "basketball/mens-college-basketball", "&groups=50"),
    MLB("mlb", "Baseball", "MLB", "baseball/mlb"),
    NHL("nhl", "Ice Hockey", "NHL", "hockey/nhl"),
    SOCCER_ALL("soccer", "Soccer", "Soccer", "soccer/all", hasTeams = false),
    PREMIER_LEAGUE("epl", "Soccer", "Premier League", "soccer/eng.1", hasScoreboard = false),
    LA_LIGA("laliga", "Soccer", "La Liga", "soccer/esp.1", hasScoreboard = false),
    BUNDESLIGA("bundesliga", "Soccer", "Bundesliga", "soccer/ger.1", hasScoreboard = false),
    SERIE_A("seriea", "Soccer", "Serie A", "soccer/ita.1", hasScoreboard = false),
    LIGUE_1("ligue1", "Soccer", "Ligue 1", "soccer/fra.1", hasScoreboard = false),
    MLS("mls", "Soccer", "MLS", "soccer/usa.1", hasScoreboard = false),
    LIGA_MX("ligamx", "Soccer", "Liga MX", "soccer/mex.1", hasScoreboard = false);

    companion object {
        fun covers(sport: String?): Boolean = entries.any { it.hasScoreboard && it.sport == sport }
    }
}

/** A team profile with its schedule and roster, loaded together for the profile dialog. */
internal data class EspnTeamPage(
    val profile: SportsTeamProfile,
    val upcoming: List<TheSportsDbEvent>,
    val recent: List<TheSportsDbEvent>
)

/**
 * Keyless adapter for ESPN's public scoreboards and team directory. Calls go straight from the
 * device to ESPN, so sports keep working without any self-hosted server.
 */
internal class EspnSportsClient(
    private val fetch: (String) -> String = { transport(it) },
    private val zoneId: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Instant = { Instant.now() }
) {
    /** Games that fall on [date] in the device's time zone. */
    suspend fun eventsForDate(sport: String, date: LocalDate): List<TheSportsDbEvent> {
        val zone = zoneId()
        val requests = scoreboardLeagues(sport).flatMap { league ->
            providerDates(date, zone).map { league to scoreboardUrl(league, it) }
        }
        return load(requests, zone).filter { it.date == date.toString() }
    }

    /** Games in play now, including any that started before midnight. */
    suspend fun liveEvents(sport: String): List<TheSportsDbEvent> =
        currentEvents(sport).filter { isGameStatusActive(it.status) }

    /** Every game from the current sports day, plus any that ran past midnight. */
    suspend fun currentEvents(sport: String): List<TheSportsDbEvent> {
        val dates = listOf(now().minusSeconds(LONGEST_GAME_SECONDS), now())
            .map { it.atZone(PROVIDER_ZONE).toLocalDate() }.distinct()
        val requests = scoreboardLeagues(sport).flatMap { league ->
            dates.map { league to scoreboardUrl(league, it) }
        }
        return load(requests, zoneId())
    }

    /**
     * Games for the Home ticker. The undated feeds return the current NFL week and the current day
     * for the other leagues, so this is four small requests. Out-of-season leagues return games
     * that are months away, so anything outside the coming week is dropped. The big
     * feeds, college football and world soccer, are only asked for when their sport is in [chosenSports].
     */
    suspend fun headlineEvents(chosenSports: Set<String> = emptySet()): List<TheSportsDbEvent> {
        val start = now().minusSeconds(24 * 3600L).toEpochMilli()
        val end = now().plusSeconds(7 * 24 * 3600L).toEpochMilli()
        return load(
            (HEADLINE_LEAGUES + CHOSEN_HEADLINE_LEAGUES.filter { it.sport in chosenSports }).map { it to "$BASE/${it.path}/scoreboard" },
            zoneId()
        ).filter { event -> event.startEpochMillis?.let { it in start..end } ?: false }
    }

    private suspend fun load(
        requests: List<Pair<EspnLeague, String>>,
        zone: ZoneId
    ): List<TheSportsDbEvent> = coroutineScope {
        val results = requests.map { (league, url) ->
            async(Dispatchers.IO) { runCatching { parseScoreboard(fetch(url), league, zone) } }
        }.awaitAll()
        // Feeds are independent: one failing must not hide games returned by the others.
        if (results.isNotEmpty() && results.all { it.isFailure }) {
            val detail = results.firstNotNullOfOrNull { it.exceptionOrNull()?.message }
            throw IllegalStateException(
                "Schedules are temporarily unavailable" + (detail?.let { ": $it" } ?: ".")
            )
        }
        results.flatMap { it.getOrDefault(emptyList()) }
            .distinctBy { it.id }
            .sortedWith(compareBy(nullsLast()) { it.startEpochMillis })
    }

    /** All teams in a league, cached for the life of the process. */
    suspend fun teams(league: EspnLeague): List<SportsTeam> = coroutineScope {
        teamCache[league] ?: async(Dispatchers.IO) {
            parseTeams(fetch("$BASE/${league.path}/teams?limit=1000"), league)
        }.await().also { if (it.isNotEmpty()) teamCache[league] = it }
    }

    /** Finds teams by city, nickname or abbreviation. Fails only if no league list could be read. */
    suspend fun searchTeams(query: String): List<SportsTeam> = coroutineScope {
        val lists = EspnLeague.entries.filter { it.hasTeams }.map { league ->
            async { runCatching { teams(league) } }
        }.awaitAll()
        if (lists.all { it.isFailure }) throw lists.first().exceptionOrNull()!!
        rankTeams(query, lists.flatMap { it.getOrDefault(emptyList()) })
    }

    /** Finds the ESPN team for a favorite saved under another provider's ID. */
    suspend fun findTeam(name: String, sport: String, league: String): SportsTeam? {
        val candidates = EspnLeague.entries.filter { it.hasTeams }
            .filter { it.label.equals(league, true) || (league.isBlank() && it.sport == sport) }
        return candidates.firstNotNullOfOrNull { candidate ->
            teams(candidate).firstOrNull { sportsTeamsMatch(it.name, name) }
        }
    }

    suspend fun teamPage(teamId: String): EspnTeamPage = coroutineScope {
        val (league, id) = requireNotNull(parseTeamId(teamId)) { "Invalid team ID." }
        val url = "$BASE/${league.path}/teams/$id"
        val profile = async(Dispatchers.IO) { parseTeamProfile(fetch(url), league, teamId) }
        val schedules = buildList {
            add("$url/schedule")
            // Soccer lists results and fixtures separately.
            if (league.sport == "Soccer") add("$url/schedule?fixture=true")
        }.map { scheduleUrl ->
            async(Dispatchers.IO) {
                runCatching { parseScoreboard(fetch(scheduleUrl), league, zoneId()) }.getOrDefault(emptyList())
            }
        }
        val events = schedules.awaitAll().flatten().distinctBy { it.id }
            .sortedWith(compareBy(nullsLast()) { it.startEpochMillis })
        val (done, ahead) = events.partition { isCompletedSportsStatus(it.status) }
        EspnTeamPage(profile.await(), ahead.take(5), done.takeLast(5).reversed())
    }

    suspend fun teamRoster(teamId: String): List<SportsPlayerProfile> = coroutineScope {
        val (league, id) = requireNotNull(parseTeamId(teamId)) { "Invalid team ID." }
        async(Dispatchers.IO) {
            parseRoster(fetch("$BASE/${league.path}/teams/$id/roster"), league)
        }.await()
    }

    companion object {
        /** Replaced by screen tests so they never touch the network. */
        @androidx.annotation.VisibleForTesting
        @Volatile
        internal var transport: (String) -> String = ::httpGet

        private const val BASE = "https://site.api.espn.com/apis/site/v2/sports"

        // A busy college-football Saturday is about 1.6 MB uncompressed.
        private const val MAX_BYTES = 8_000_000
        private const val LONGEST_GAME_SECONDS = 8 * 3600L
        private const val TEAM_ID_PREFIX = "espn-"

        /** ESPN files each game under its US Eastern calendar date. */
        private val PROVIDER_ZONE: ZoneId = ZoneId.of("America/New_York")
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        private val HEADLINE_LEAGUES =
            listOf(EspnLeague.NFL, EspnLeague.NBA, EspnLeague.NHL, EspnLeague.MLB)
        private val CHOSEN_HEADLINE_LEAGUES = listOf(EspnLeague.NCAA_FOOTBALL, EspnLeague.SOCCER_ALL)
        private val teamCache = ConcurrentHashMap<EspnLeague, List<SportsTeam>>()

        fun isEspnTeamId(teamId: String): Boolean = parseTeamId(teamId) != null

        private fun parseTeamId(teamId: String): Pair<EspnLeague, String>? {
            if (!teamId.startsWith(TEAM_ID_PREFIX)) return null
            val parts = teamId.removePrefix(TEAM_ID_PREFIX).split("-")
            val league = EspnLeague.entries.firstOrNull { it.key == parts.first() } ?: return null
            val id = parts.getOrNull(1)?.takeIf { it.matches(Regex("\\d{1,12}")) } ?: return null
            return if (parts.size == 2) league to id else null
        }

        private fun scoreboardLeagues(sport: String) =
            EspnLeague.entries.filter { it.hasScoreboard && it.sport == sport }

        private fun scoreboardUrl(league: EspnLeague, date: LocalDate) =
            "$BASE/${league.path}/scoreboard?dates=${date.format(DateTimeFormatter.BASIC_ISO_DATE)}" +
                "&limit=400${league.scoreboardQuery}"

        /** The ESPN dates that overlap one local calendar day. */
        internal fun providerDates(date: LocalDate, zone: ZoneId): List<LocalDate> {
            val start = date.atStartOfDay(zone).withZoneSameInstant(PROVIDER_ZONE).toLocalDate()
            val end = date.plusDays(1).atStartOfDay(zone).minusSeconds(1)
                .withZoneSameInstant(PROVIDER_ZONE).toLocalDate()
            return listOf(start, end).distinct()
        }

        /** Reads ESPN times, which omit seconds ("2026-12-25T18:00Z") and so fail Instant.parse. */
        private fun parseInstant(value: String): Instant? =
            runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()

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

        /** Parses scoreboard and team-schedule responses, which share one event format. */
        internal fun parseScoreboard(body: String, league: EspnLeague, zone: ZoneId): List<TheSportsDbEvent> =
            JSONObject(body).optJSONArray("events").objects().mapNotNull { parseEvent(it, league, zone) }

        private fun parseEvent(event: JSONObject, league: EspnLeague, zone: ZoneId): TheSportsDbEvent? {
            val id = event.text("id") ?: return null
            val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: return null
            val type = competition.optJSONObject("status")?.optJSONObject("type") ?: JSONObject()
            val state = type.optString("state")
            var home = "TBD"
            var away = "TBD"
            var homeScore: String? = null
            var awayScore: String? = null
            var homeBadge: SportsTeamBadge? = null
            var awayBadge: SportsTeamBadge? = null
            competition.optJSONArray("competitors").objects().forEach { side ->
                val team = side.optJSONObject("team")
                val name = team?.text("displayName") ?: "TBD"
                val badge = team?.let {
                    SportsTeamBadge(
                        abbreviation = it.text("abbreviation"),
                        shortName = it.text("shortDisplayName"),
                        logoUrl = it.text("logo")?.takeIf { url -> url.startsWith("https://") },
                        color = it.text("color"),
                        alternateColor = it.text("alternateColor")
                    )
                }
                // Scoreboards give a plain value; team schedules wrap it in an object.
                val score = side.optJSONObject("score")?.text("displayValue") ?: side.text("score")
                // ESPN reports 0-0 before kickoff; that is not a score yet.
                val shownScore = score.takeUnless { state == "pre" }
                if (side.optString("homeAway") == "home") {
                    home = name
                    homeScore = shownScore
                    homeBadge = badge
                } else {
                    away = name
                    awayScore = shownScore
                    awayBadge = badge
                }
            }

            val timestamp = event.optString("date")
            val start = parseInstant(timestamp)
            val local = start?.atZone(zone)
            val timeKnown = competition.optBoolean("timeValid", event.optBoolean("timeValid", true))
            // An unconfirmed kickoff carries a placeholder time, so only its calendar date is real.
            val date = when {
                start == null -> timestamp.take(10)
                timeKnown -> local?.toLocalDate().toString()
                else -> start.atZone(PROVIDER_ZONE).toLocalDate().toString()
            }
            val leagueName = if (league == EspnLeague.SOCCER_ALL) {
                soccerCompetitionName(event.optJSONObject("season")?.optString("slug").orEmpty())
            } else {
                league.label
            }
            return TheSportsDbEvent(
                id = id,
                name = event.text("name") ?: "$away at $home",
                sport = league.sport,
                league = leagueName,
                homeTeam = home,
                awayTeam = away,
                homeScore = homeScore,
                awayScore = awayScore,
                date = date,
                time = if (timeKnown) local?.format(TIME_FORMAT) else "Time TBD",
                status = displayStatus(type, state),
                eventUrl = safeEspnEventUrl(event),
                startEpochMillis = start?.toEpochMilli(),
                fromEspn = true,
                homeBadge = homeBadge,
                awayBadge = awayBadge,
                broadcasts = parseBroadcasts(competition)
            )
        }

        /** Scoreboards list these under "geoBroadcasts"; team schedules put the same objects in "broadcasts". */
        private fun parseBroadcasts(competition: JSONObject): List<SportsBroadcast> =
            listOf("geoBroadcasts", "broadcasts")
                .map { key ->
                    competition.optJSONArray(key).objects().mapNotNull { entry ->
                        if (entry.optJSONObject("type")?.optString("shortName").equals("Radio", ignoreCase = true)) return@mapNotNull null
                        val name = entry.optJSONObject("media")?.text("shortName") ?: return@mapNotNull null
                        SportsBroadcast(name, entry.optJSONObject("market")?.optString("type").equals("National", ignoreCase = true))
                    }
                }
                .firstOrNull { it.isNotEmpty() }.orEmpty()
                .distinctBy { it.name }.sortedByDescending { it.national }

        /**
         * ESPN's label is a clock ("2nd 4:25") or a date ("12/25 - 1:00 PM EST"), which says nothing
         * about whether the game is on. Make its authoritative state explicit for filters and alerts.
         */
        private fun displayStatus(type: JSONObject, state: String): String {
            val detail = type.text("shortDetail") ?: type.text("description") ?: "Scheduled"
            return when {
                state == "in" -> "In Progress • $detail"
                state == "pre" -> "Scheduled"
                state == "post" && type.optBoolean("completed", true) ->
                    if (isCompletedSportsStatus(detail)) detail else "Final • $detail"
                else -> detail
            }
        }

        /** "2026-27-english-premier-league" becomes "English Premier League". */
        private fun soccerCompetitionName(slug: String): String {
            val name = Regex("^\\d{4}(?:-\\d{2,4})?-(.+)$").find(slug)?.groupValues?.get(1) ?: return "Soccer"
            return name.split("-").filter { it.isNotBlank() }
                .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.US) } }
                .ifBlank { "Soccer" }
        }

        internal fun parseTeams(body: String, league: EspnLeague): List<SportsTeam> =
            JSONObject(body).optJSONArray("sports")?.optJSONObject(0)
                ?.optJSONArray("leagues")?.optJSONObject(0)
                ?.optJSONArray("teams").objects().mapNotNull { entry ->
                    val team = entry.optJSONObject("team") ?: return@mapNotNull null
                    val id = team.text("id") ?: return@mapNotNull null
                    SportsTeam(
                        id = "$TEAM_ID_PREFIX${league.key}-$id",
                        name = team.text("displayName") ?: return@mapNotNull null,
                        sport = league.sport,
                        league = league.label,
                        country = "",
                        badgeUrl = team.logoUrl(),
                        abbreviation = team.text("abbreviation").orEmpty()
                    )
                }

        /** Every query word must match. Exact names come first, then professional teams before college. */
        internal fun rankTeams(query: String, teams: List<SportsTeam>): List<SportsTeam> {
            val wanted = canonicalSportsTeamName(query)
            val words = wanted.split(" ").filter { it.isNotBlank() }
            if (words.isEmpty()) return emptyList()
            return teams.mapNotNull { team ->
                val name = normalizedSportsTeamName(team.name)
                val nameWords = name.split(" ")
                val rank = when {
                    name == wanted || team.abbreviation.equals(wanted, true) -> 0
                    words.all { word -> nameWords.any { it == word } } -> 1
                    words.all { word -> nameWords.any { it.startsWith(word) } } -> 2
                    words.all { word -> name.contains(word) } -> 3
                    else -> return@mapNotNull null
                }
                rank to team
            }.sortedWith(compareBy({ it.first }, { it.second.league.startsWith("NCAA") })).map { it.second }.take(MAX_SEARCH_RESULTS)
        }

        private fun parseTeamProfile(body: String, league: EspnLeague, teamId: String): SportsTeamProfile {
            val team = requireNotNull(JSONObject(body).optJSONObject("team")) { "Team details are not available." }
            val venue = team.optJSONObject("franchise")?.optJSONObject("venue")
            val address = venue?.optJSONObject("address")
            val record = team.optJSONObject("record")?.optJSONArray("items")?.optJSONObject(0)?.text("summary")
            return SportsTeamProfile(
                id = teamId,
                name = team.text("displayName") ?: "Unknown team",
                description = "",
                formed = "",
                stadium = venue?.text("fullName").orEmpty(),
                location = listOfNotNull(address?.text("city"), address?.text("state")).joinToString(", "),
                league = league.label,
                website = null,
                badgeUrl = team.logoUrl(),
                sport = league.sport,
                record = listOfNotNull(record, team.text("standingSummary")).joinToString(" • ")
            )
        }

        /** Football groups players by unit; other sports return one flat list. */
        internal fun parseRoster(body: String, league: EspnLeague): List<SportsPlayerProfile> {
            val root = JSONObject(body)
            val teamName = root.optJSONObject("team")?.text("displayName").orEmpty()
            return root.optJSONArray("athletes").objects()
                .flatMap { entry -> entry.optJSONArray("items")?.objects() ?: listOf(entry) }
                .mapNotNull { player ->
                    val id = player.text("id") ?: return@mapNotNull null
                    val birthplace = player.optJSONObject("birthPlace")
                    SportsPlayerProfile(
                        id = "$TEAM_ID_PREFIX$id",
                        name = player.text("displayName") ?: return@mapNotNull null,
                        team = teamName,
                        sport = league.sport,
                        position = player.optJSONObject("position")?.text("displayName").orEmpty(),
                        nationality = player.text("citizenship").orEmpty(),
                        number = player.text("jersey").orEmpty(),
                        dateBorn = player.text("dateOfBirth")?.take(10).orEmpty(),
                        birthLocation = listOfNotNull(
                            birthplace?.text("city"), birthplace?.text("state") ?: birthplace?.text("country")
                        ).joinToString(", "),
                        height = player.text("displayHeight").orEmpty(),
                        weight = player.text("displayWeight").orEmpty(),
                        description = "",
                        thumbUrl = player.optJSONObject("headshot")?.text("href")
                            ?.takeIf { it.startsWith("https://", true) },
                        cutoutUrl = null
                    )
                }
        }

        private const val MAX_SEARCH_RESULTS = 40

        private fun JSONObject.logoUrl(): String? =
            optJSONArray("logos")?.optJSONObject(0)?.text("href")?.takeIf { it.startsWith("https://", true) }

        private fun JSONArray?.objects(): List<JSONObject> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

        private fun JSONObject.text(key: String): String? {
            if (isNull(key)) return null
            val value = opt(key)
            if (value is JSONObject || value is JSONArray) return null
            return value.toString().takeIf { it.isNotBlank() && it != "null" }
        }

        private fun httpGet(url: String): String {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_000
                readTimeout = 9_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "2pct-tv-android")
            }
            try {
                val code = connection.responseCode
                check(code in 200..299) { "sports provider returned HTTP $code" }
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(output.size() + count <= MAX_BYTES) { "sports provider response was too large" }
                        output.write(buffer, 0, count)
                    }
                }
                return output.toString(Charsets.UTF_8.name())
            } finally {
                connection.disconnect()
            }
        }
    }
}
