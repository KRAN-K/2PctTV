package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ApiFootballClientTest {
    @Test
    fun parsesLiveFixtureScoresAndStatus() {
        val json = """
            {
              "data": [{
                "fixture": {
                  "id": 12345,
                  "date": "2026-12-08T19:45:00+00:00",
                  "status": {"short": "2H", "long": "Second Half"}
                },
                "league": {"name": "Premier League"},
                "teams": {
                  "home": {"name": "Arsenal"},
                  "away": {"name": "Chelsea"}
                },
                "goals": {"home": 2, "away": 1}
              }]
            }
        """.trimIndent()

        val events = ApiFootballClient.parseLiveFixtures(json)

        assertEquals(1, events.size)
        val event = events.single()
        assertEquals("12345", event.id)
        assertEquals("Arsenal", event.homeTeam)
        assertEquals("Chelsea", event.awayTeam)
        assertEquals("2", event.homeScore)
        assertEquals("1", event.awayScore)
        assertEquals("Premier League", event.league)
        assertEquals("2H", event.status)
        assertEquals("19:45", event.time)
        assertTrue(event.sport == "Soccer")
    }

    @Test
    fun emptyLiveResponseReturnsNoFixtures() {
        assertTrue(ApiFootballClient.parseLiveFixtures("""{"data":[]}""").isEmpty())
    }
}
