package com.euthopiar.ui.sports

import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.ui.home.areCategoryTabsPinned
import com.euthopiar.ui.home.gameMoment
import com.euthopiar.ui.home.teamColor
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSportsStateTest {
    private val now = Instant.parse("2026-12-25T12:00:00Z")
    private val niners = FavoriteSportsTeam("134948", "San Francisco 49ers", "American Football", "NFL", "", null)

    private val football = setOf("American Football")

    private fun game(id: String, status: String, home: String = "Home", hoursAhead: Long = 2, score: String? = null) =
        TheSportsDbEvent(
            id, "Away at $home", "American Football", "NFL", home, "Away", score, score,
            "2026-12-25", "1:00 PM", status, startEpochMillis = now.plusSeconds(hoursAhead * 3600).toEpochMilli()
        )

    @Test
    fun favoritesLeadThenLiveThenUpcomingThenFinished() {
        val state = buildHomeSportsState(
            listOf(
                game("done", "Final", score = "7"),
                game("next", "Scheduled"),
                game("live", "In Progress • 2nd 4:25", score = "3"),
                game("mine", "Scheduled", home = "San Francisco 49ers", hoursAhead = 60)
            ),
            listOf(niners), football
        )
        assertEquals(listOf("mine"), state.favoriteEvents.map { it.id })
        fun shown(live: Boolean, upcoming: Boolean) = state.stripEvents(live, upcoming).map { it.id }
        assertEquals(listOf("mine", "live", "next", "done"), shown(live = true, upcoming = true))
        assertEquals(listOf("mine", "next", "done"), shown(live = false, upcoming = true))
        assertEquals(listOf("live", "done"), shown(live = true, upcoming = false))
    }

    @Test
    fun onlyChosenSportsShowOnHomeAndOnlyWhileOneIsLive() {
        val nfl = game("nfl", "Scheduled")
        val mine = game("mine", "Scheduled", home = "San Francisco 49ers")
        val nba = (1..30).map { game("nba$it", "In Progress • 2nd", score = "3").copy(sport = "Basketball") }
        fun shown(events: List<TheSportsDbEvent>, chosen: Set<String>, live: Boolean = true) =
            buildHomeSportsState(events, listOf(niners), chosen).stripEvents(live, true).map { it.id }

        // Other sports are live, but none that was chosen.
        assertEquals(emptyList<String>(), shown(nba + nfl + mine, football))
        assertEquals(emptyList<String>(), shown(nba + nfl + mine, emptySet()))
        // Without live games there is nothing to wait for, so upcoming ones still show.
        assertEquals(listOf("mine", "nfl"), shown(nba + nfl + mine, football, live = false))
        // Only the chosen sport is counted, and every live game of it.
        val live = nfl.copy(id = "live", status = "In Progress • 1st")
        assertEquals(listOf("mine", "live", "nfl"), shown(nba + nfl + mine + live, football))
        assertEquals(nba.map { it.id }, shown(nba + nfl + mine + live, setOf("Basketball")))
        // The Sports tab still lists everything.
        assertTrue(buildHomeSportsState(nba + mine, listOf(niners), football).topEvents.any { it.sport == "Basketball" })
    }

    @Test
    fun collegeFootballCountsWhileLiveWithoutCrowdingOutTheNfl() {
        fun college(id: String, status: String, home: String = "Home") = game(id, status, home).copy(league = "NCAA Football")
        val bowls = (1..30).map { college("bowl$it", "Scheduled") } + college("over", "Final")
        val nfl = game("nfl", "Scheduled", hoursAhead = 60)
        fun shown(events: List<TheSportsDbEvent>, vararg favorites: FavoriteSportsTeam) =
            buildHomeSportsState(events, favorites.toList(), football).stripEvents(true, true).map { it.id }

        assertEquals(emptyList<String>(), shown(bowls + nfl))
        assertEquals(listOf("live", "nfl"), shown(bowls + college("live", "In Progress • 2nd") + nfl))
        val trojans = niners.copy(id = "espn-ncaaf-30", name = "USC Trojans", league = "NCAA Football")
        val mine = college("mine", "Scheduled", home = "USC Trojans")
        assertEquals(listOf("mine", "live", "nfl"), shown(bowls + mine + college("live", "In Progress • 2nd") + nfl, trojans))
    }

    @Test
    fun aFavoriteLeadsTheLiveGames() {
        val events = listOf(
            game("live", "In Progress • 2nd 4:25", score = "3"),
            game("mine", "In Progress • 1st 9:00", home = "San Francisco 49ers", score = "3")
        )
        assertEquals(listOf("mine", "live"), buildHomeSportsState(events, listOf(niners), football).topEvents.map { it.id })
    }

    @Test
    fun theSportsListPutsLiveGamesFirstAndKeepsTheRestInOrder() {
        val events = listOf(
            game("early", "Final", score = "7"), game("live1", "In Progress • 2nd", score = "3"),
            game("later", "Scheduled"), game("live2", "In Progress • 1st", score = "0")
        )
        assertEquals(listOf("live1", "live2", "early", "later"), liveFirst(events).map { it.id })
    }

    @Test
    fun broadcastButtonsCoverNationalServicesOnce() {
        val channels = listOf(
            SportsBroadcast("ESPN", true), SportsBroadcast("ABC", true), SportsBroadcast("Netflix", true),
            SportsBroadcast("CW", true), SportsBroadcast("CBS", false)
        )
        assertEquals(listOf("ESPN", "Netflix"), broadcastServices(channels).map { it.label })
    }

    @Test
    fun notLoadedIsDifferentFromNoGames() {
        assertFalse(buildHomeSportsState(null, emptyList(), football).loaded)
        assertTrue(buildHomeSportsState(emptyList(), emptyList(), football).loaded)
    }

    @Test
    fun gameMomentIsShortForEveryStage() {
        val next = game("1", "Scheduled")
        assertEquals("1:00 PM", gameMoment(next, LocalDate.parse("2026-12-25")))
        assertEquals("Fri 1:00 PM", gameMoment(next, LocalDate.parse("2026-12-23")))
        assertEquals("Dec 25", gameMoment(next, LocalDate.parse("2026-12-01")))
        assertEquals("2nd 4:25", gameMoment(game("1", "In Progress • 2nd 4:25", score = "3")))
        assertEquals("Final", gameMoment(game("1", "Final", score = "3")))
    }

    @Test
    fun teamColorSkipsColorsThatVanishOnBlack() {
        fun badge(color: String?, alternate: String?) = SportsTeamBadge("SF", "49ers", null, color, alternate)
        assertEquals(teamColor(badge("aa0000", null)), teamColor(badge("000000", "aa0000")))
        assertNotEquals(teamColor(badge("aa0000", null)), teamColor(null))
        assertEquals(teamColor(null), teamColor(badge("not-a-color", "")))
    }

    @Test
    fun tabsPinOnlyOnceTheyReachTheHeader() {
        val header = 200
        assertFalse(areCategoryTabsPinned(emptyList(), header))
        assertFalse(areCategoryTabsPinned(listOf("home_sports_strip" to 0, "hero_carousel" to 1), header))
        assertFalse(areCategoryTabsPinned(listOf("hero_carousel" to -300, "category_tabs" to 200), header))
        assertTrue(areCategoryTabsPinned(listOf("hero_carousel" to -400, "category_tabs" to 150), header))
        assertTrue(areCategoryTabsPinned(listOf("stremio_row" to -50), header))
    }

    @Test
    fun teamSummaryLeavesOutTheHomeCountry() {
        assertEquals("NFL • American Football", teamSummary("NFL", "American Football", "United States"))
        assertEquals("Premier League • Soccer • England", teamSummary("Premier League", "Soccer", "England"))
    }

    @Test
    fun olderFavoritesWithoutASportFallBackToTheirLeague() {
        assertEquals("American Football", favoriteTeamSport(niners.copy(sport = "")))
    }
}
