package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AmericanFootballClientTest {

    @Test
    fun scoreboardUsesLocalCalendarDateAndTime() {
        val json = """
            {
              "events": [{
                "id": "401000001",
                "date": "2026-12-13T02:30:00Z",
                "name": "Away at Home",
                "links": [{"rel": ["summary"], "href": "https://www.espn.com/nfl/game/_/gameId/401000001"}],
                "competitions": [{
                  "status": {"type": {"state": "pre", "shortDetail": "Scheduled"}},
                  "competitors": [
                    {"homeAway": "home", "team": {"displayName": "Home"}, "score": "0"},
                    {"homeAway": "away", "team": {"displayName": "Away"}, "score": "0"}
                  ]
                }]
              }]
            }
        """.trimIndent()

        val events = AmericanFootballClient.parseScoreboard(
            json,
            "NFL",
            LocalDate.parse("2026-12-13"),
            liveOnly = false,
            zoneId = ZoneId.of("America/Los_Angeles")
        )

        assertEquals(1, events.size)
        assertEquals("2026-12-12", events.single().date)
        assertEquals("6:30 PM", events.single().time)
        assertEquals("Home", events.single().homeTeam)
        assertEquals("Away", events.single().awayTeam)
        assertEquals("https://www.espn.com/nfl/game/_/gameId/401000001", events.single().eventUrl)
    }

    @Test
    fun eventLinksRejectNonHttpsAndUntrustedHosts() {
        val unsafe = org.json.JSONObject("{\"links\":[{\"href\":\"http://www.espn.com/nfl/game/1\"},{\"href\":\"https://evil.example/nfl/game/1\"}]}")
        assertNull(AmericanFootballClient.safeEspnEventUrl(unsafe))
    }

    @Test
    fun liveFeedExcludesScheduledAndFinalGames() {
        val json = """
            {
              "events": [
                {
                  "id": "live",
                  "date": "2026-12-13T02:30:00Z",
                  "competitions": [{
                    "status": {"type": {"state": "in", "shortDetail": "2nd Quarter"}},
                    "competitors": [
                      {"homeAway": "home", "team": {"displayName": "Home"}, "score": "7"},
                      {"homeAway": "away", "team": {"displayName": "Away"}, "score": "3"}
                    ]
                  }]
                },
                {
                  "id": "scheduled",
                  "date": "2026-12-13T20:00:00Z",
                  "competitions": [{"status": {"type": {"state": "pre"}}}]
                },
                {
                  "id": "final",
                  "date": "2026-12-12T20:00:00Z",
                  "competitions": [{"status": {"type": {"state": "post"}}}]
                }
              ]
            }
        """.trimIndent()

        val events = AmericanFootballClient.parseScoreboard(
            json,
            "NFL",
            LocalDate.parse("2026-12-13"),
            liveOnly = true,
            zoneId = ZoneId.of("UTC")
        )

        assertEquals(1, events.size)
        assertEquals("live", events.single().id)
        assertEquals("7", events.single().homeScore)
        assertEquals("3", events.single().awayScore)
        assertTrue(events.single().status!!.contains("In Progress"))
        assertTrue(events.single().status!!.contains("2nd Quarter"))
        assertTrue(isGameStatusActive(events.single().status))

    }
}

