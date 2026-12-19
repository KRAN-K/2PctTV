package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsStatusTest {

    @Test
    fun normalizedSportsStatus_collapsesRepeatedWhitespace() {
        assertEquals("full time", normalizedSportsStatus("  FULL\t  TIME\n"))
    }

    @Test
    fun normalizedSportsTeamName_ignoresPunctuationAndWhitespaceDifferences() {
        assertEquals("st johns", normalizedSportsTeamName("St. John's"))
        assertEquals(normalizedSportsTeamName("St. John's"), normalizedSportsTeamName("  ST JOHNS  "))
    }

    @Test
    fun completedStatus_recognizesNormalizedProviderValues() {
        assertTrue(isCompletedSportsStatus(" FULL\t TIME "))
        assertTrue(isCompletedSportsStatus("Final  /  OT"))
        assertFalse(isCompletedSportsStatus("  In   Progress "))
    }

    @Test
    fun upcomingStatus_recognizesNormalizedProviderValues() {
        assertTrue(isUpcomingSportsStatus("  NOT\t STARTED "))
        assertTrue(isUpcomingSportsStatus(" Scheduled "))
        assertFalse(isUpcomingSportsStatus("  LIVE "))
    }
    @Test
    fun activeStatus_recognizesProviderLabelsAndRejectsNegativePhrases() {
        assertTrue(isGameStatusActive("LIVE"))
        assertTrue(isGameStatusActive("2nd Qtr"))
        assertTrue(isGameStatusActive("3rd period"))
        assertTrue(isGameStatusActive("In Progress"))
        assertFalse(isGameStatusActive("Not live"))
        assertFalse(isGameStatusActive("Not in progress"))
        assertFalse(isGameStatusActive("Final"))
    }
}
