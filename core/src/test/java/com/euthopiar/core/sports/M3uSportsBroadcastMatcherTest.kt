package com.euthopiar.core.sports

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uSportsBroadcastMatcherTest {
    @Test
    fun matchesOfficialBroadcastNamesAndKnownAliasesExactly() {
        val channels = M3uSportsPlaylistParser.parse(
            """
            #EXTM3U
            #EXTINF:-1,SportsNet ESPN HD
            https://example.org/espn.m3u8
            #EXTINF:-1,FOX Sports 1 1080p
            https://example.org/fs1.m3u8
            #EXTINF:-1,FOX News HD
            https://example.org/fox-news.m3u8
            """.trimIndent()
        )

        val matches = M3uSportsBroadcastMatcher.match(
            listOf("ESPN", "FS1"),
            channels
        )

        assertEquals(
            listOf("https://example.org/fs1.m3u8"),
            matches.map { it.streamUrl }
        )
    }

    @Test
    fun doesNotGuessFromPartialNamesOrTeamNames() {
        val channels = M3uSportsPlaylistParser.parse(
            """
            #EXTM3U
            #EXTINF:-1,ESPN Deportes
            https://example.org/deportes.m3u8
            #EXTINF:-1,Chiefs TV
            https://example.org/chiefs.m3u8
            """.trimIndent()
        )

        assertEquals(
            emptyList<M3uSportsChannel>(),
            M3uSportsBroadcastMatcher.match(listOf("ESPN", "Kansas City Chiefs"), channels)
        )
    }

    @Test
    fun matchesByGroupWhenPlaylistUsesGenericChannelName() {
        val channels = M3uSportsPlaylistParser.parse(
            """
            #EXTM3U
            #EXTINF:-1 group-title="ESPN",Channel 12
            https://example.org/channel12.m3u8
            """.trimIndent()
        )

        assertEquals(
            listOf("https://example.org/channel12.m3u8"),
            M3uSportsBroadcastMatcher.match(listOf("ESPN"), channels).map { it.streamUrl }
        )
    }
}
