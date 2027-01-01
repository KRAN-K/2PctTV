package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SportsChannelConfigTest {
    private val sample = """
    {
      "category": "Sports",
      "defaultChannelId": "tsn1",
      "channels": [
        {"id":"tsn1","name":"TSN 1","kind":"third-party","url":"https://cdn.example/1.mpd","drm":{"scheme":"clearkey","kid":"aa","key":"bb"},"enabled":true},
        {"id":"tsn2","name":"TSN 2","kind":"licensed","url":"https://cdn.example/2.mpd","drm":{"scheme":"provider-managed","kid":null,"key":null},"enabled":true},
        {"id":"tsn3","name":"TSN 3","kind":"third-party","url":null,"drm":{"scheme":"clearkey","kid":null,"key":null},"enabled":false}
      ]
    }
    """.trimIndent()

    @Test
    fun parsesChannelsWithDrm() {
        val category = SportsChannelConfig.fromJson(sample)
        assertEquals("Sports", category.category)
        assertEquals("tsn1", category.defaultChannelId)
        assertEquals(3, category.channels.size)
        val first = category.channels.first()
        assertEquals("https://cdn.example/1.mpd", first.url)
        assertEquals("aa:bb", first.clearKeyLicense)
    }

    @Test
    fun providerManagedChannelCarriesNoClearKey() {
        val category = SportsChannelConfig.fromJson(sample)
        assertNull(category.channels[1].clearKeyLicense)
    }

    @Test
    fun unconfiguredChannelsAreSkippedInOrdering() {
        val category = SportsChannelConfig.fromJson(sample)
        assertEquals(listOf("tsn1", "tsn2"), category.orderedCandidates().map { it.id })
        assertEquals("tsn1", category.initialChannel()?.id)
    }

    @Test
    fun missingChannelsArrayFails() {
        try {
            SportsChannelConfig.fromJson("""{"category":"Sports"}""")
            throw AssertionError("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }
}