package com.euthopiar.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uSportsPlaylistParserTest {
    @Test
    fun parsesChannelMetadataAndUrl() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-id="espn.us" tvg-logo="https://example.org/espn.png" group-title="Sports",ESPN
            https://streams.example.org/espn.m3u8
        """.trimIndent()

        val channels = M3uSportsPlaylistParser.parse(playlist)

        assertEquals(1, channels.size)
        assertEquals("ESPN", channels.single().name)
        assertEquals("Sports", channels.single().group)
        assertEquals("espn.us", channels.single().tvgId)
        assertEquals("https://example.org/espn.png", channels.single().logoUrl)
        assertEquals("https://streams.example.org/espn.m3u8", channels.single().streamUrl)
    }

    @Test
    fun skipsNonHttpAndMalformedEntriesButContinues() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1,Local file
            file:///sdcard/video.mp4
            #EXTINF:-1,Unsupported scheme
            javascript:alert(1)
            #EXTINF:-1,Valid channel
            https://example.org/live.m3u8
        """.trimIndent()

        val channels = M3uSportsPlaylistParser.parse(playlist)

        assertEquals(listOf("Valid channel"), channels.map { it.name })
    }

    @Test
    fun preservesStandardVlcRequestHeadersForThePlayer() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 group-title=\"Sports\",Sports Channel
            #EXTVLCOPT:http-user-agent=2PctTV-Test
            #EXTVLCOPT:http-referrer=https://example.org/
            #EXTVLCOPT:http-origin=https://example.org
            #EXTVLCOPT:http-cookie=session=ignored
            https://example.org/live.m3u8
        """.trimIndent()

        val channel = M3uSportsPlaylistParser.parse(playlist).single()

        assertEquals("2PctTV-Test", channel.headers["User-Agent"])
        assertEquals("https://example.org/", channel.headers["Referer"])
        assertEquals("https://example.org", channel.headers["Origin"])
        assertEquals(3, channel.headers.size)
    }

    @Test
    fun acceptsSingleQuotedAttributesAndUtf8Bom() {
        val playlist = "\uFEFF#EXTM3U\n#EXTINF:-1 group-title='Sports',College Football\nhttps://example.org/game.m3u8"

        val channels = M3uSportsPlaylistParser.parse(playlist)

        assertEquals(1, channels.size)
        assertEquals("Sports", channels.single().group)
        assertTrue(channels.single().name.contains("Football"))
    }
    @Test
    fun readsExplicitLanguageAndFiltersOnlyKnownNonEnglishChannels() {
        val playlist = """
            #EXTM3U
            #EXTINF:-1 tvg-language="English",English News
            https://example.org/en.m3u8
            #EXTINF:-1 tvg-language="Spanish",Spanish News
            https://example.org/es.m3u8
            #EXTINF:-1 tvg-language="Multi",Dual Audio
            https://example.org/multi.m3u8
            #EXTINF:-1,Unlabelled Channel
            https://example.org/unknown.m3u8
        """.trimIndent()

        val channels = M3uSportsPlaylistParser.parse(playlist)
        assertEquals(listOf("English", "Spanish", "Multi", null), channels.map { it.audioLanguage })
        assertEquals(
            listOf("English News", "Dual Audio", "Unlabelled Channel"),
            M3uSportsPlaylistParser.filterEnglishOnly(channels, enabled = true).map { it.name }
        )
        assertEquals(4, M3uSportsPlaylistParser.filterEnglishOnly(channels, enabled = false).size)
    }

}
