package com.euthopiar.ui.sports

import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.ui.home.areCategoryTabsPinned
import com.euthopiar.ui.home.tickerDetail
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSportsStateTest {
    private val now = Instant.parse("2026-12-25T12:00:00Z")
    private val niners = FavoriteSportsTeam("134948", "San Francisco 49ers", "American Football", "NFL", "", null)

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
            listOf(niners), now
        )
        assertEquals(listOf("mine", "live", "next", "done"), state.topEvents.map { it.id })
        assertEquals(listOf("live"), state.live.map { it.id })
        assertTrue("60 hours away is too early to alert", state.upcomingForFavorites.isEmpty())
    }

    @Test
    fun upcomingAlertsAreOnlyForSavedTeamsWithinADay() {
        val state = buildHomeSportsState(
            listOf(game("other", "Scheduled"), game("mine", "Scheduled", home = "San Francisco 49ers")),
            listOf(niners), now
        )
        assertEquals(listOf("mine"), state.upcomingForFavorites.map { it.id })
    }

    @Test
    fun notLoadedIsDifferentFromNoGames() {
        assertFalse(buildHomeSportsState(null, emptyList(), now).loaded)
        assertTrue(buildHomeSportsState(emptyList(), emptyList(), now).loaded)
    }

    @Test
    fun tickerShowsKickoffBeforeAGameAndScoreDuringIt() {
        assertEquals("Fri, Dec 25 • 1:00 PM", tickerDetail(game("1", "Scheduled")))
        assertEquals("3 – 3 • 2nd 4:25", tickerDetail(game("1", "In Progress • 2nd 4:25", score = "3")))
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
