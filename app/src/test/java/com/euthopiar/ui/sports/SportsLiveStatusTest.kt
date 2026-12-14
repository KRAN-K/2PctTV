package com.euthopiar.ui.sports

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsLiveStatusTest {
    @Test
    fun recognizesCommonInProgressStatuses() {
        listOf("Live", "In Progress", "1H", "2H", "HT", "Q2", "P1", "Top 3", "Bottom 7", "Halftime").forEach { status ->
            assertTrue("$status should be live", isActiveSportsStatus(status))
        }
    }

    @Test
    fun rejectsScheduledCompletedAndMissingStatuses() {
        listOf(null, "", "NS", "Not Started", "Scheduled", "FT", "AET", "Final", "Finished", "Postponed", "Cancelled").forEach { status ->
            assertFalse("$status should not be live", isActiveSportsStatus(status))
        }
    }
}
