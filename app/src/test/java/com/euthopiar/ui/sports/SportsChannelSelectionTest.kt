package com.euthopiar.ui.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SportsChannelSelectionTest {
    private val category=SportsChannelCategory("Sports","tsn1",listOf(
        SportsChannel("tsn1","TSN 1","third-party","https://example.test/1.mpd"),
        SportsChannel("tsn2","TSN 2","third-party","https://example.test/2.mpd"),
        SportsChannel("tsn4","TSN 4","third-party","https://example.test/4.mpd"),
        SportsChannel("tsn5","TSN 5","third-party","https://example.test/5.mpd")
    ))
    @Test fun defaultIsFirstAndPreselected() {
        assertEquals(listOf("tsn1","tsn2","tsn4","tsn5"),category.orderedCandidates().map{it.id})
        assertEquals("tsn1",category.initialChannel()?.id)
    }
    @Test fun failoverSkipsAttemptedChannels() {
        assertEquals("tsn2",category.nextAfterFailure("tsn1",setOf("tsn1"))?.id)
        assertEquals("tsn4",category.nextAfterFailure("tsn2",setOf("tsn1","tsn2"))?.id)
    }
    @Test fun noCandidateAfterAllFailed() {
        assertNull(category.nextAfterFailure("tsn5",setOf("tsn1","tsn2","tsn4","tsn5")))
    }
    @Test fun unconfiguredChannelsAreNotTried() {
        val empty=category.copy(channels=category.channels.map{it.copy(url=null)})
        assertNull(empty.initialChannel())
    }
}
