package com.euthopiar.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ContentRegionPresetTest {
    @Test
    fun missingRegionDefaultsToUnitedStates() {
        assertEquals(ContentRegionPreset.UNITED_STATES, ContentRegionPreset.fromId(null))
    }

    @Test
    fun unknownRegionDefaultsToUnitedStates() {
        assertEquals(ContentRegionPreset.UNITED_STATES, ContentRegionPreset.fromId("not-a-region"))
    }

    @Test
    fun explicitRegionIsPreserved() {
        assertEquals(ContentRegionPreset.JAPAN, ContentRegionPreset.fromId("jp"))
    }
}
