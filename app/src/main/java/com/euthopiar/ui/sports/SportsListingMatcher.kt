package com.euthopiar.ui.sports

import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** One live item from an add-on's catalog, such as "NFL: 49ers @ Chiefs". */
data class SportsListing(
    val id: String,
    val title: String,
    val description: String = "",
    /** Catalog name, genres and similar text that may name the sport or league. */
    val category: String = "",
    val released: String? = null
)

/** How well a listing's date agrees with the game. Higher is better. */
internal enum class ListingDateMatch { UNKNOWN, NEARBY_DAY, SAME_GAME }

/**
 * Decides whether an add-on's listing is a particular game. It prefers showing nothing over showing
 * the wrong matchup: both teams must be named exactly, and any stated sport, league or date must agree.
 */
internal object SportsListingMatcher {
    fun match(
        event: TheSportsDbEvent,
        listing: SportsListing,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): ListingDateMatch? {
        val everything = "${listing.title}\n${listing.description}\n${listing.category}"
        val titleWords = words(listing.title)
        if (titleWords.any { it in NOT_A_LIVE_GAME }) return null
        val eventWords = words("${event.name} ${event.league}")
        if (titleWords.any { it in OTHER_SQUADS } != eventWords.any { it in OTHER_SQUADS }) return null

        val competitions = competitionsIn("${listing.title} ${listing.category}")
            .ifEmpty { competitionsIn(everything) }
        val eventCompetition = competitionsIn(event.league).firstOrNull { it.sport == event.sport }
        val sameSport = competitions.filter { it.sport == event.sport }
        if (competitions.isNotEmpty() && sameSport.isEmpty()) return null
        // "NBA" on a WNBA game is a conflict; a bare "Basketball" is not.
        val namedLeagues = sameSport.filter { it.league != null }
        if (eventCompetition?.league != null && namedLeagues.isNotEmpty() &&
            namedLeagues.none { it.league == eventCompetition.league }
        ) return null

        val teams = (listOf(listing.title) + listing.description.lines())
            .firstNotNullOfOrNull { matchTeams(event, it) } ?: return null
        val start = event.startEpochMillis?.let(Instant::ofEpochMilli)
        val listingStart = startIn(everything) ?: listing.released?.let(::parseInstant)
            // Some add-ons fill this with an unrelated date, so only a plausible one counts.
            ?.takeIf { start == null || Duration.between(start, it).abs() < Duration.ofDays(30) }
        val date = matchDate(event, everything, start, listingStart, zone) ?: return null

        val sameStart = start != null && listingStart != null &&
            Duration.between(start, listingStart).abs() <= Duration.ofHours(3)
        // Names shared between sports ("Giants vs Cardinals", any college) need something else to agree.
        if ((!teams.distinctive || isCollege(event)) && sameSport.isEmpty() && !sameStart) return null
        if (date != ListingDateMatch.SAME_GAME && teams.homeAwaySwapped) return null
        // An undated listing days before kickoff is more likely the teams' previous meeting.
        if (date == ListingDateMatch.UNKNOWN && start != null &&
            Duration.between(now, start) > Duration.ofHours(36)
        ) return null
        return date
    }

    private class TeamsMatch(val distinctive: Boolean, val homeAwaySwapped: Boolean)

    private fun matchTeams(event: TheSportsDbEvent, line: String): TeamsMatch? {
        val home = teamNames(event.homeTeam, event.homeBadge, event)
        val away = teamNames(event.awayTeam, event.awayBadge, event)
        val clean = CLOCK.replace(DATES.fold(line) { text, pattern -> pattern.replace(text, " | ") }, " | ")
        val segments = clean.split(SEGMENT_BREAK).map { it.trim() }.filter { it.isNotEmpty() }
        val pairs = segments.mapNotNull { segment ->
            val sides = segment.split(VERSUS)
            if (sides.size == 2) Triple(sides[0], sides[1], AWAY_AT_HOME.containsMatchIn(segment)) else null
        } + segments.zipWithNext { first, second -> Triple(first, second, false) }
        for ((first, second, awayFirst) in pairs) {
            val left = listedName(first, event.sport)
            val right = listedName(second, event.sport)
            fun fits(leftNames: TeamNames, rightNames: TeamNames) = left in leftNames.all && right in rightNames.all
            val inOrder = fits(away, home)
            if (inOrder || fits(home, away)) {
                val (leftNames, rightNames) = if (inOrder) away to home else home to away
                return TeamsMatch(
                    distinctive = left in leftNames.distinctive || right in rightNames.distinctive,
                    homeAwaySwapped = awayFirst && !inOrder
                )
            }
        }
        return null
    }

    private class TeamNames(val distinctive: Set<String>, val shared: Set<String>) {
        val all = distinctive + shared
    }

    private fun teamNames(name: String, badge: SportsTeamBadge?, event: TheSportsDbEvent): TeamNames {
        val full = teamKey(name, event.sport)
        val distinctive = mutableSetOf(full)
        val shared = mutableSetOf<String>()
        fun add(value: String?) {
            val key = teamKey(value.orEmpty(), event.sport)
            if (key.isNotBlank()) (if (key in SHARED_NICKNAMES) shared else distinctive).add(key)
        }
        add(badge?.shortName)
        badge?.abbreviation?.let { teamKey(it, event.sport) }?.takeIf { it.length >= 2 }?.let(shared::add)
        if (competitionsIn(event.league).any { it.league in US_PRO_LEAGUES }) {
            val parts = full.split(" ")
            val nickname = badge?.shortName?.let { teamKey(it, event.sport) }?.takeIf { full.endsWith(" $it") } ?: parts.last()
            val city = full.removeSuffix(nickname).trim().split(" ").filter { it.isNotEmpty() }
            // "Sox" alone could be either team.
            if (city.isNotEmpty() && nickname != "sox") add(nickname)
            if (city.size >= 2) add(city.joinToString("") { it.take(1) } + " $nickname")
            badge?.abbreviation?.let { add("$it $nickname") }
        }
        return TeamNames(distinctive, shared)
    }

    /** Drops quality tags and league names around a listed team, then normalizes it. */
    private fun listedName(side: String, sport: String): String {
        val kept = words(side).dropWhile { it in NOISE }.dropLastWhile { it in NOISE }
        return teamKey(kept.joinToString(" "), sport)
    }

    private fun teamKey(name: String, sport: String): String {
        val plain = words(name).joinToString(" ")
        val expanded = if (sport == "Soccer") SOCCER_ALIASES[plain] ?: plain else canonicalSportsTeamName(plain)
        val withoutClub = expanded.split(" ").filterNot { it in CLUB_WORDS }.joinToString(" ")
        return withoutClub.ifBlank { expanded }
    }

    private fun words(text: String): List<String> =
        normalizedSportsTeamName(
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        ).split(" ").filter { it.isNotEmpty() }

    private fun isCollege(event: TheSportsDbEvent) =
        competitionsIn(event.league).any { it.league == "college" }

    private fun matchDate(
        event: TheSportsDbEvent, text: String, start: Instant?, listingStart: Instant?, zone: ZoneId
    ): ListingDateMatch? {
        if (listingStart != null && start != null) {
            return ListingDateMatch.SAME_GAME
                .takeIf { Duration.between(start, listingStart).abs() <= Duration.ofHours(12) }
        }
        val day = start?.atZone(zone)?.toLocalDate()
            ?: runCatching { LocalDate.parse(event.date) }.getOrNull()
            ?: return ListingDateMatch.UNKNOWN
        val days = listingStart?.let { listOf(it.atZone(zone).toLocalDate()) } ?: datesIn(text, day)
        if (days.isEmpty()) return ListingDateMatch.UNKNOWN
        return when (days.minOf { abs(ChronoUnit.DAYS.between(day, it)) }) {
            0L -> ListingDateMatch.SAME_GAME
            // The add-on may use another time zone.
            1L -> ListingDateMatch.NEARBY_DAY
            else -> null
        }
    }

    private fun startIn(text: String): Instant? = ISO_INSTANT.find(text)?.value?.let(::parseInstant)

    private fun parseInstant(value: String): Instant? = runCatching {
        java.time.OffsetDateTime.parse(value.trim()).toInstant()
    }.getOrNull()

    /** Every date the text could mean. Dates without a year take the one nearest [near]. */
    private fun datesIn(text: String, near: LocalDate): List<LocalDate> {
        fun of(year: String?, month: Int?, day: String): LocalDate? = runCatching {
            val monthDay = MonthDay.of(month!!, day.toInt())
            val fullYear = year?.takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) it + 2000 else it }
            if (fullYear != null) {
                LocalDate.of(fullYear, monthDay.month, monthDay.dayOfMonth)
            } else {
                (near.year - 1..near.year + 1).map(monthDay::atYear).minBy { abs(ChronoUnit.DAYS.between(near, it)) }
            }
        }.getOrNull()
        fun month(name: String) = MONTHS.indexOf(name.take(3).lowercase()).takeIf { it >= 0 }?.plus(1)
        return buildList {
            ISO_DATE.findAll(text).forEach { add(of(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3])) }
            MONTH_FIRST.findAll(text).forEach { add(of(it.groupValues[3], month(it.groupValues[1]), it.groupValues[2])) }
            DAY_FIRST.findAll(text).forEach { add(of(it.groupValues[3], month(it.groupValues[2]), it.groupValues[1])) }
            SLASHED.findAll(text).forEach {
                val (first, second, year) = it.destructured
                add(of(year, first.toInt(), second))
                add(of(year, second.toInt(), first))
            }
        }.filterNotNull()
    }

    internal data class Competition(val sport: String, val league: String?)

    internal fun competitionsIn(text: String): Set<Competition> {
        val padded = " ${words(text).joinToString(" ")} "
        val found = COMPETITIONS.filter { (phrase, _) -> " $phrase " in padded }
        // "College Basketball" should not also count as plain "Basketball", nor "Women's NBA" as the NBA.
        return found.filterNot { (phrase, _) -> found.any { it.first != phrase && " $phrase " in " ${it.first} " } }
            .map { it.second }.toSet()
    }

    private const val FOOTBALL = "American Football"
    private val COMPETITIONS = listOf(
        "nfl" to Competition(FOOTBALL, "nfl"),
        "american football" to Competition(FOOTBALL, null),
        "ncaaf" to Competition(FOOTBALL, "college"),
        "cfb" to Competition(FOOTBALL, "college"),
        "college football" to Competition(FOOTBALL, "college"),
        "ncaa football" to Competition(FOOTBALL, "college"),
        "nba" to Competition("Basketball", "nba"),
        "wnba" to Competition("Basketball", "wnba"),
        "ncaab" to Competition("Basketball", "college"),
        "college basketball" to Competition("Basketball", "college"),
        "mens college basketball" to Competition("Basketball", "college"),
        "ncaa basketball" to Competition("Basketball", "college"),
        "basketball" to Competition("Basketball", null),
        "mlb" to Competition("Baseball", "mlb"),
        "baseball" to Competition("Baseball", null),
        "nhl" to Competition("Ice Hockey", "nhl"),
        "hockey" to Competition("Ice Hockey", null),
        "ice hockey" to Competition("Ice Hockey", null),
        "soccer" to Competition("Soccer", null),
        "mls" to Competition("Soccer", null),
        "premier league" to Competition("Soccer", null),
        "epl" to Competition("Soccer", null),
        "la liga" to Competition("Soccer", null),
        "laliga" to Competition("Soccer", null),
        "serie a" to Competition("Soccer", null),
        "bundesliga" to Competition("Soccer", null),
        "ligue 1" to Competition("Soccer", null),
        "champions league" to Competition("Soccer", null),
        "europa league" to Competition("Soccer", null)
    )
    private val US_PRO_LEAGUES = setOf("nfl", "nba", "wnba", "mlb", "nhl")

    /** Nicknames used by teams in more than one major league. */
    private val SHARED_NICKNAMES = setOf("giants", "cardinals", "rangers", "kings", "jets", "panthers")
    private val CLUB_WORDS = setOf("fc", "cf", "afc", "sc")
    private val SOCCER_ALIASES = mapOf(
        "man utd" to "manchester united",
        "man united" to "manchester united",
        "man city" to "manchester city",
        "spurs" to "tottenham hotspur",
        "wolves" to "wolverhampton wanderers",
        "psg" to "paris saint germain",
        "barca" to "barcelona",
        "inter milan" to "internazionale"
    )
    private val NOT_A_LIVE_GAME = setOf("replay", "replays", "highlight", "highlights", "condensed", "recap")
    private val OTHER_SQUADS = setOf("women", "womens", "w", "ladies", "u18", "u19", "u20", "u21", "u23", "youth", "reserves")
    private val NOISE = setOf(
        "live", "watch", "stream", "sd", "hd", "fhd", "uhd", "4k", "720p", "1080p", "2160p", "60fps",
        "game", "match", "today", "tonight", "english", "spanish", "en", "es", "home", "away", "feed", "tv",
        "nfl", "nba", "wnba", "mlb", "nhl", "ncaa", "ncaaf", "ncaab", "mls", "epl",
        "football", "basketball", "baseball", "hockey", "soccer"
    )
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|" +
        "sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val ISO_INSTANT = Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?(?:Z|[+-]\\d{2}:\\d{2})")
    private val ISO_DATE = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})")
    private val MONTH_FIRST = Regex("\\b$MONTH\\.? (\\d{1,2})(?:st|nd|rd|th)?\\b(?:,? (\\d{4}))?", RegexOption.IGNORE_CASE)
    private val DAY_FIRST = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)? $MONTH\\b(?:,? (\\d{4}))?", RegexOption.IGNORE_CASE)
    private val SLASHED = Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?\\b")
    private val DATES = listOf(ISO_INSTANT, ISO_DATE, MONTH_FIRST, DAY_FIRST, SLASHED)
    private val CLOCK = Regex("\\b\\d{1,2}:\\d{2}\\s*(?:[ap]\\.?m\\b\\.?)?|\\b\\d{1,2}\\s*[ap]m\\b", RegexOption.IGNORE_CASE)
    private val SEGMENT_BREAK = Regex("[:|()\\[\\]–—•·]|\\s-\\s")
    private val VERSUS = Regex("\\s+(?:vs?\\.?|versus|at)\\s+|\\s*@\\s*", RegexOption.IGNORE_CASE)
    private val AWAY_AT_HOME = Regex("\\s+at\\s+|@", RegexOption.IGNORE_CASE)
}
