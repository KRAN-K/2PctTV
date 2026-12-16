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
            assertTrue("$status should be live", isActiveSportsStatus(status))
        }
    }

    @Test
    fun rejectsScheduledCompletedAndMissingStatuses() {
        listOf(null, "", "NS", "Not Started", "Scheduled", "FT", "AET", "Final", "Finished", "Postponed", "Cancelled", "Abandoned", "Suspended", "Completed").forEach { status ->
            assertFalse("$status should not be live", isActiveSportsStatus(status))
        }
    }
}
