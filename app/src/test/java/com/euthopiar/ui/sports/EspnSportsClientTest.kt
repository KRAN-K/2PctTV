package com.euthopiar.ui.sports

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EspnSportsClientTest {
    private val losAngeles = ZoneId.of("America/Los_Angeles")

    private fun event(
        id: String,
        date: String,
        state: String,
        detail: String,
        completed: Boolean = state == "post",
        homeScore: String = "\"0\"",
        extra: String = ""
    ) = """
        {"id": "$id", "date": "$date", "name": "Away at Home",
         "links": [{"href": "https://www.espn.com/nfl/game/_/gameId/$id"}],
         "competitions": [{ $extra
           "status": {"type": {"state": "$state", "completed": $completed, "shortDetail": "$detail"}},
           "competitors": [
             {"homeAway": "home", "team": {"displayName": "Home"}, "score": $homeScore},
             {"homeAway": "away", "team": {"displayName": "Away"}, "score": "0"}
           ]}]}
    """

    private fun board(vararg events: String) = """{"events": [${events.joinToString(",")}]}"""

    private fun parse(vararg events: String) =
        EspnSportsClient.parseScoreboard(board(*events), EspnLeague.NFL, losAngeles)

    @Test
    fun readsKickoffTimesThatOmitSeconds() {
        // The format ESPN really sends. An 8:15 PM Eastern game must not move to the next day.
        val game = parse(event("1", "2026-12-26T01:15Z", "pre", "12/25 - 8:15 PM EST")).single()

        assertEquals("2026-12-25", game.date)
        assertEquals("5:15 PM", game.time)
        assertEquals(Instant.parse("2026-12-26T01:15:00Z").toEpochMilli(), game.startEpochMillis)
        assertEquals("https://www.espn.com/nfl/game/_/gameId/1", game.eventUrl)
    }

    @Test
    fun scheduledGamesCountAsUpcomingAndHaveNoScore() {
        val game = parse(event("1", "2026-12-26T01:15Z", "pre", "12/25 - 8:15 PM EST")).single()

        assertTrue(isUpcomingSportsStatus(game.status))
        assertFalse(isGameStatusActive(game.status))
        assertNull(game.homeScore)
        assertNull(game.awayScore)
    }

    @Test
    fun liveFinishedAndPostponedGamesAreToldApart() {
        val games = parse(
            event("live", "2026-12-25T18:00Z", "in", "2nd 4:25", homeScore = "\"7\""),
            event("overtime", "2026-12-25T18:00Z", "post", "Final/OT"),
            event("shootout", "2026-12-25T18:00Z", "post", "FT-Pens"),
            event("postponed", "2026-12-25T18:00Z", "post", "Postponed", completed = false)
        ).associateBy { it.id }

        assertTrue(isGameStatusActive(games.getValue("live").status))
        assertEquals("7", games.getValue("live").homeScore)
        assertTrue(isCompletedSportsStatus(games.getValue("overtime").status))
        assertTrue(isCompletedSportsStatus(games.getValue("shootout").status))
        assertFalse(isCompletedSportsStatus(games.getValue("postponed").status))
        assertFalse(isGameStatusActive(games.getValue("postponed").status))
    }

    @Test
    fun readsScheduleScoresWrappedInAnObject() {
        val game = parse(
            event("1", "2026-12-20T18:00Z", "post", "Final", homeScore = """{"value": 27.0, "displayValue": "27"}""")
        ).single()
        assertEquals("27", game.homeScore)
    }

    @Test
    fun readsWhoCarriesTheGameWithoutRadio() {
        fun channel(type: String, market: String, name: String) =
            """{"type":{"shortName":"$type"},"market":{"type":"$market"},"media":{"shortName":"$name"}}"""
        val channels = listOf(
            channel("TV", "Home", "NESN"), channel("Radio", "National", "ERADM"), channel("Streaming", "National", "ESPN+")
        ).joinToString()
        fun read(competition: String) = EspnSportsClient.parseScoreboard(
            """{"events":[{"id":"1","date":"2026-12-25T21:30Z","name":"A at B","competitions":[{$competition}]}]}""",
            EspnLeague.NHL, losAngeles
        ).single().broadcasts
        val expected = listOf(SportsBroadcast("ESPN+", true), SportsBroadcast("NESN", false))
        assertEquals(expected, read(""""broadcasts":[{"market":"national","names":["ESPN+"]}],"geoBroadcasts":[$channels]"""))
        assertEquals("team schedules", expected, read(""""broadcasts":[$channels]"""))
        assertTrue(read(""""broadcasts":[]""").isEmpty())
    }

    @Test
    fun unconfirmedKickoffShowsItsRealDateWithoutAFakeTime() {
        val game = parse(event("1", "2027-01-10T05:00Z", "pre", "TBD", extra = "\"timeValid\": false,")).single()
        assertEquals("2027-01-10", game.date)
        assertEquals("Time TBD", game.time)
    }

    @Test
    fun asksOnlyForProviderDatesThatOverlapTheLocalDay() {
        val day = LocalDate.parse("2026-12-25")
        assertEquals(listOf(day), EspnSportsClient.providerDates(day, ZoneId.of("America/New_York")))
        assertEquals(listOf(day, day.plusDays(1)), EspnSportsClient.providerDates(day, losAngeles))
        // UTC evenings in the US belong to the previous provider date.
        assertEquals(listOf(day.minusDays(1), day), EspnSportsClient.providerDates(day, ZoneId.of("UTC")))
    }

    @Test
    fun oneFailedLeagueDoesNotHideTheOther() = runBlocking {
        val client = EspnSportsClient(fetch = { url ->
            if ("college-football" in url) error("down") else board(event("1", "2026-12-25T18:00Z", "pre", "x"))
        }, zoneId = { losAngeles })
        assertEquals(listOf("1"), client.eventsForDate("American Football", LocalDate.parse("2026-12-25")).map { it.id })
    }

    @Test
    fun totalFailureIsReportedInsteadOfAnEmptySchedule() {
        val client = EspnSportsClient(fetch = { error("offline") }, zoneId = { losAngeles })
        val failure = runCatching {
            runBlocking { client.eventsForDate("American Football", LocalDate.parse("2026-12-25")) }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }

    @Test
    fun liveGamesSurviveMidnight() = runBlocking {
        val urls = Collections.synchronizedList(mutableListOf<String>())
        val client = EspnSportsClient(
            fetch = { url ->
                urls += url
                if ("/nfl/" in url && "20261225" in url) board(event("late", "2026-12-26T03:15Z", "in", "4th 2:00")) else board()
            },
            zoneId = { ZoneId.of("America/New_York") },
            now = { Instant.parse("2026-12-26T05:30:00Z") } // 12:30 AM Eastern on the 26th
        )
        assertEquals(listOf("late"), client.liveEvents("American Football").map { it.id })
        assertTrue(urls.any { "20261226" in it })
    }

    @Test
    fun headlinesDropOutOfSeasonGames() = runBlocking {
        val client = EspnSportsClient(
            fetch = { url ->
                if ("/mlb/" in url) board(event("spring", "2027-02-19T18:05Z", "pre", "x"))
                else if ("/nfl/" in url) board(event("nfl", "2026-12-27T18:00Z", "pre", "x"))
                else board()
            },
            now = { Instant.parse("2026-12-25T12:00:00Z") }
        )
        assertEquals(listOf("nfl"), client.headlineEvents().map { it.id })
    }

    @Test
    fun headlinesAskForTheBigFeedsOnlyWhenTheirSportIsChosen() = runBlocking {
        val client = EspnSportsClient(
            fetch = { url -> if ("/soccer/" in url) board(event("cup", "2026-12-25T18:00Z", "pre", "x"))
                else if ("/college-football/" in url) board(event("bowl", "2026-12-25T19:00Z", "in", "x")) else board() },
            now = { Instant.parse("2026-12-25T12:00:00Z") }
        )
        assertEquals(emptyList<String>(), client.headlineEvents().map { it.id })
        assertEquals(listOf("cup"), client.headlineEvents(setOf("Soccer")).map { it.id })
        val college = client.headlineEvents(setOf("American Football")).single()
        assertEquals("bowl", college.id)
        // The label the Home row recognizes college games by.
        assertEquals(EspnLeague.NCAA_FOOTBALL.label, college.league)
    }

    private fun team(league: EspnLeague, id: String, name: String, abbreviation: String) =
        SportsTeam("espn-${league.key}-$id", name, league.sport, league.label, "", null, abbreviation)

    @Test
    fun searchPutsTheObviousTeamFirst() {
        val teams = listOf(
            team(EspnLeague.NCAA_FOOTBALL, "125", "Grand Valley State Lakers", "GVSU"),
            team(EspnLeague.NBA, "13", "Los Angeles Lakers", "LAL"),
            team(EspnLeague.NFL, "25", "San Francisco 49ers", "SF"),
            team(EspnLeague.NCAA_FOOTBALL, "2429", "Charlotte 49ers", "CLT"),
            team(EspnLeague.NFL, "6", "Dallas Cowboys", "DAL"),
            team(EspnLeague.NBA, "7", "Dallas Mavericks", "DAL")
        )
        assertEquals("San Francisco 49ers", EspnSportsClient.rankTeams("49ers", teams).first().name)
        assertEquals("Los Angeles Lakers", EspnSportsClient.rankTeams("lakers", teams).first().name)
        assertEquals("San Francisco 49ers", EspnSportsClient.rankTeams("sf 49ers", teams).single().name)
        assertEquals("San Francisco 49ers", EspnSportsClient.rankTeams("san fran", teams).single().name)
        assertEquals(listOf("Dallas Cowboys", "Dallas Mavericks"), EspnSportsClient.rankTeams("dallas", teams).map { it.name })
        assertTrue(EspnSportsClient.rankTeams("zzz", teams).isEmpty())
    }

    @Test
    fun rosterReadsGroupedAndFlatLists() {
        val player = """{"id": "1", "displayName": "Player One", "jersey": "3", "position": {"displayName": "Guard"}}"""
        val flat = """{"athletes": [$player]}"""
        val grouped = """{"athletes": [{"position": "offense", "items": [$player]}]}"""
        assertEquals("Player One", EspnSportsClient.parseRoster(flat, EspnLeague.NBA).single().name)
        assertEquals("Guard", EspnSportsClient.parseRoster(grouped, EspnLeague.NFL).single().position)
    }

    @Test
    fun recognisesOnlyItsOwnTeamIds() {
        assertTrue(EspnSportsClient.isEspnTeamId("espn-nfl-25"))
        listOf("134948", "espn-nfl-", "espn-xyz-25", "espn-nfl-../x", "espn-nfl-25-1").forEach {
            assertFalse(it, EspnSportsClient.isEspnTeamId(it))
        }
    }

    @Test
    fun eventLinksRejectNonHttpsAndUntrustedHosts() {
        val unsafe = org.json.JSONObject("{\"links\":[{\"href\":\"http://www.espn.com/nfl/game/1\"},{\"href\":\"https://evil.example/nfl/game/1\"}]}")
        assertNull(EspnSportsClient.safeEspnEventUrl(unsafe))
    }

    @Test
    fun theSportsDbTimesMoveToTheLocalDay() {
        val game = TheSportsDbEvent(
            "1", "A vs B", "Tennis", "ATP", "A", "B", null, null, "2026-12-26", "01:15:00", "NS"
        ).inZone(losAngeles)
        assertEquals("2026-12-25", game.date)
        assertEquals("5:15 PM", game.time)
    }
}
