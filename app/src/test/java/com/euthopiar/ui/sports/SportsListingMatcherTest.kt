package com.euthopiar.ui.sports

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SportsListingMatcherTest {
    private val kickoff = Instant.parse("2026-12-27T21:25:00Z")
    private val now = Instant.parse("2026-12-27T20:00:00Z")

    private fun game(
        away: String, home: String, sport: String = "American Football", league: String = "NFL",
        awayShort: String? = null, homeShort: String? = null, awayCode: String? = null, homeCode: String? = null
    ) = TheSportsDbEvent(
        "1", "$away at $home", sport, league, home, away, null, null, "2026-12-27", "9:25 PM", "Scheduled",
        startEpochMillis = kickoff.toEpochMilli(),
        homeBadge = SportsTeamBadge(homeCode, homeShort, null, null, null),
        awayBadge = SportsTeamBadge(awayCode, awayShort, null, null, null)
    )

    private val ninersAtChiefs = game("San Francisco 49ers", "Kansas City Chiefs", awayShort = "49ers", homeShort = "Chiefs", awayCode = "SF", homeCode = "KC")

    private fun match(
        event: TheSportsDbEvent, title: String, description: String = "", category: String = "", released: String? = null, at: Instant = now
    ) = SportsListingMatcher.match(event, SportsListing("id", title, description, category, released), at, ZoneOffset.UTC)

    @Test
    fun acceptsTheUsualWaysAddOnsNameAGame() {
        listOf(
            "San Francisco 49ers vs Kansas City Chiefs",
            "Kansas City Chiefs vs. San Francisco 49ers",
            "49ers @ Chiefs",
            "NFL: SF 49ers at KC Chiefs (1080p)",
            "NFL | Week 17 | 49ers v Chiefs | 4:25 PM",
            "San Francisco 49ers - Kansas City Chiefs",
            "LIVE NFL 49ers vs Chiefs HD",
            "NFL: SF @ KC"
        ).forEach { assertNotNull(it, match(ninersAtChiefs, it)) }
    }

    @Test
    fun readsTheMatchupFromTheDescriptionWhenTheTitleIsAChannel() {
        assertNotNull(match(ninersAtChiefs, "NFL Game 3", description = "49ers at Chiefs\nKickoff 4:25"))
    }

    @Test
    fun rejectsOtherMatchupsAndThingsThatAreNotTheGame() {
        listOf(
            "49ers vs Rams", "Chiefs vs Raiders", "San Francisco 49ers", "NFL RedZone", "ESPN",
            "49ers vs Chiefs Replay", "49ers vs Chiefs Highlights", "49ers vs Chiefs Women"
        ).forEach { assertNull(it, match(ninersAtChiefs, it)) }
    }

    @Test
    fun rejectsTheReturnGameWithHomeAndAwaySwapped() {
        assertNull(match(ninersAtChiefs, "Chiefs @ 49ers"))
        // The date settles it when the add-on simply has the sides the wrong way round.
        assertEquals(ListingDateMatch.SAME_GAME, match(ninersAtChiefs, "Chiefs @ 49ers, Dec 27"))
    }

    @Test
    fun checksTheDate() {
        assertEquals(ListingDateMatch.SAME_GAME, match(ninersAtChiefs, "49ers vs Chiefs", released = "2026-12-27T21:00:00.000Z"))
        assertEquals(ListingDateMatch.SAME_GAME, match(ninersAtChiefs, "49ers vs Chiefs (12/27)"))
        assertEquals(ListingDateMatch.NEARBY_DAY, match(ninersAtChiefs, "49ers vs Chiefs - 28 Dec 2026"))
        assertEquals(ListingDateMatch.UNKNOWN, match(ninersAtChiefs, "49ers vs Chiefs"))
        assertNull(match(ninersAtChiefs, "49ers vs Chiefs 2026-10-20"))
        assertNull(match(ninersAtChiefs, "49ers vs Chiefs", released = "2026-12-29T21:00:00Z"))
    }

    @Test
    fun ignoresAnImplausibleReleaseDate() {
        assertEquals(ListingDateMatch.UNKNOWN, match(ninersAtChiefs, "49ers vs Chiefs", released = "1970-01-01T00:00:00Z"))
    }

    @Test
    fun anUndatedListingDoesNotCountDaysBeforeKickoff() {
        assertNull(match(ninersAtChiefs, "49ers vs Chiefs", at = kickoff.minusSeconds(5 * 86_400)))
    }

    @Test
    fun teamNamesSharedBetweenSportsNeedTheSportToAgree() {
        val football = game("New York Giants", "Arizona Cardinals", awayShort = "Giants", homeShort = "Cardinals", awayCode = "NYG", homeCode = "ARI")
        assertNull("could be baseball", match(football, "Giants vs Cardinals"))
        assertNull(match(football, "Giants vs Cardinals", category = "MLB"))
        assertNotNull(match(football, "Giants vs Cardinals", category = "NFL Games"))
        assertNotNull(match(football, "New York Giants vs Arizona Cardinals"))
        assertNull("city codes alone could be Giants at Royals", match(ninersAtChiefs, "SF @ KC"))
    }

    @Test
    fun leagueMustAgree() {
        val college = game(
            "Michigan Wolverines", "Ohio State Buckeyes", league = "College Football", awayShort = "Michigan", homeShort = "Ohio State"
        )
        assertNotNull(match(college, "NCAAF: Michigan vs Ohio State"))
        assertNull(match(college, "NCAAB: Michigan vs Ohio State"))
        assertNull("college teams play every sport", match(college, "Michigan vs Ohio State"))
        assertNull(match(college, "NCAAF: Michigan State vs Ohio State"))
        val aces = game("Las Vegas Aces", "New York Liberty", "Basketball", "WNBA", "Aces", "Liberty")
        assertNotNull(match(aces, "Aces vs Liberty"))
        assertNull(match(aces, "NBA: Aces vs Liberty"))
    }

    @Test
    fun soccerNamesAllowForClubSuffixesAccentsAndShortForms() {
        val derby = game("Manchester United", "Manchester City", "Soccer", "English Premier League", "Man United", "Man City")
        assertNotNull(match(derby, "Man Utd vs Man City"))
        assertNotNull(match(derby, "EPL: Manchester City FC v Manchester United FC"))
        assertNull(match(derby, "Manchester United U21 vs Manchester City U21"))
        assertNull(match(derby, "Manchester United vs Newcastle"))
        val madrid = game("Atlético Madrid", "Real Madrid", "Soccer", "LaLiga")
        assertNotNull(match(madrid, "Real Madrid vs Atletico Madrid"))
    }

    @Test
    fun soxNeedsItsColor() {
        val sox = game("Boston Red Sox", "Chicago White Sox", "Baseball", "MLB", "Red Sox", "White Sox")
        assertNotNull(match(sox, "Red Sox vs White Sox"))
        assertNull(match(sox, "Sox vs Sox"))
    }
}
