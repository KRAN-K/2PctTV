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

    @Test
    fun defaultRegionSectionsCarryNoCountryWording() {
        val feeds = com.euthopiar.core.util.TmdbBridge.buildRegionalCoreFeeds(
            ContentRegionPreset.UNITED_STATES, "2026-12-25", "key"
        )
        val qualifier = Regex("\\b(US|United States)\\b")
        val labels = feeds.flatMap { listOfNotNull(it.title, it.subtitle) } +
            ContentRegionPreset.entries.flatMap { listOf(it.displayName, it.subtitle, it.cleanName) }
        labels.forEach { label ->
            assertEquals("Unexpected region wording in '$label'", false, qualifier.containsMatchIn(label))
            assertEquals("Untidy spacing in '$label'", label.trim().replace(Regex("\\s{2,}"), " "), label)
        }
        assertEquals("Trending Now", feeds.first().title)
        assertEquals("Popular Movies", feeds[1].title)
        assertEquals(feeds.size, feeds.map { it.title }.distinct().size)
    }

    @Test
    fun otherRegionsKeepTheirSectionNames() {
        val feeds = com.euthopiar.core.util.TmdbBridge.buildRegionalCoreFeeds(
            ContentRegionPreset.JAPAN, "2026-12-25", "key"
        )
        assertEquals("Trending in Japan", feeds.first().title)
        assertEquals("Popular Japan Movies", feeds[1].title)
    }
}
