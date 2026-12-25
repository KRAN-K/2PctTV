package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsLiveStatusTest {
    @Test
    fun footballIsTheDefaultSelectedSport() {
        assertEquals("American Football", SportsFeedState().selectedSport)
    }

    @Test
    fun recognizesCommonInProgressStatuses() {
        listOf(
            "Live", "In Progress", "In Play", "Playing", "1H", "2H", "HT", "Q2", "P1",
            "Top 3", "Bottom 7", "Halftime", "1st Half", "2nd Half",
            "1st Quarter", "4th Quarter", "2nd Period"
        ).forEach { status ->
            assertTrue("$status should be live", isGameStatusActive(status))
        }
    }

    @Test
    fun classifiesCompletedStatusesWithoutTreatingScheduledEventsAsResults() {
        listOf("FT", "AET", "PEN", "Final", "Finished", "Full Time", "Completed", "Final/OT").forEach { status ->
            assertTrue("$status should be a result", isCompletedSportsStatus(status))
            assertFalse("$status should not be upcoming", isUpcomingSportsStatus(status))
        }
    }

    @Test
    fun classifiesUpcomingStatusesWithoutTreatingUnknownStatusesAsScheduled() {
        listOf(null, "", "NS", "Not Started", "Scheduled", "Upcoming", "Pre-game").forEach { status ->
            assertTrue("$status should be upcoming", isUpcomingSportsStatus(status))
            assertFalse("$status should not be a result", isCompletedSportsStatus(status))
        }
        listOf("Live", "HT", "1H", "Postponed", "Cancelled", "Suspended", "TBD status").forEach { status ->
            assertFalse("$status should not be upcoming", isUpcomingSportsStatus(status))
        }
    }

    @Test
    fun gameStartAlertOnlyFiresWhenEventTransitionsIntoLivePlay() {
        // Snapshots are stored as "score|status". No snapshot means no baseline, so no alert.
        assertTrue(shouldNotifyGameStarted("-|NS", "1H"))
        assertFalse(shouldNotifyGameStarted(null, "Live"))
        assertFalse(shouldNotifyGameStarted("0-0|1H", "2H"))
        assertFalse(shouldNotifyGameStarted("2-1|FT", "Live"))
        assertFalse(shouldNotifyGameStarted("-|NS", "Scheduled"))
    }

    @Test
    fun rejectsScheduledCompletedAndMissingStatuses() {
        listOf(null, "", "NS", "Not Started", "Scheduled", "FT", "AET", "Final", "Finished", "Postponed", "Cancelled", "Abandoned", "Suspended", "Completed").forEach { status ->
            assertFalse("$status should not be live", isGameStatusActive(status))
        }
    }
}
