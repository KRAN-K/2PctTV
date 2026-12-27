package com.euthopiar.ui.sports

import com.euthopiar.core.addons.AddonManifestParser
import com.euthopiar.core.addons.ManagedAddon
import com.euthopiar.core.streams.StreamItem
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Collections
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SportsStreamResolverTest {
    private val start = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS)
    private val event = TheSportsDbEvent(
        "1", "49ers at Chiefs", "American Football", "NFL", "Kansas City Chiefs", "San Francisco 49ers", null, null,
        start.toString().take(10), null, "Scheduled", startEpochMillis = start.toEpochMilli()
    )
    private val requests = Collections.synchronizedList(mutableListOf<String>())

    private fun addon(name: String, catalogs: String, types: String = "\"tv\"", enabled: Boolean = true): ManagedAddon {
        val url = "https://$name.test/manifest.json"
        val manifest = """{"id":"$name","name":"$name","version":"1.0.0","types":[$types],
            "resources":["catalog","stream"],"idPrefixes":["$name:"],"catalogs":[$catalogs]}"""
        return ManagedAddon(url, AddonManifestParser.parse(url, manifest), enabled = enabled)
    }

    private fun live(name: String) = addon(name, """{"type":"tv","id":"live","name":"Live"}""")

    private fun listing(id: String, title: String, released: Instant? = start, type: String = "tv") =
        """{"id":"$id","type":"$type","name":"$title"${released?.let { ""","released":"$it"""" }.orEmpty()}}"""

    private fun page(vararg listings: String) = """{"metas":[${listings.joinToString()}]}"""

    private fun stream(url: String, quality: String = "1080p FHD") =
        StreamItem(name = "Feed", url = url, quality = quality, addonName = "a", addonId = "a")

    private fun find(
        addons: List<ManagedAddon>,
        streams: (String) -> List<StreamItem> = { listOf(stream("https://cdn.test/$it.m3u8")) },
        timeoutMs: Long = 5_000,
        respond: suspend (String) -> String
    ) = runBlocking {
        SportsStreamResolver({ url -> requests += url; respond(url) }, { streams(it) }, timeoutMs).find(event, addons)
    }

    private fun SportsWatchResult.searched() = this as SportsWatchResult.Searched

    @Test
    fun findsTheGameAcrossAddOnsAndSkipsOtherGames() {
        val result = find(listOf(live("a"), live("b"))) { url ->
            if ("a.test" in url) page(listing("a:1", "49ers vs Rams"), listing("a:2", "49ers vs Chiefs"))
            else page(listing("b:9", "NFL: SF 49ers @ KC Chiefs"))
        }.searched()
        assertEquals(setOf("a:2", "b:9"), result.options.map { it.listingId }.toSet())
        assertEquals(listOf(1, 1), result.options.map { it.sourceCount })
        assertTrue(result.failedAddons.isEmpty())
    }

    @Test
    fun onlyEnabledAddOnsWithLiveCatalogsAreAsked() {
        val movies = addon("movies", """{"type":"movie","id":"top","name":"Top"}""", "\"movie\"")
        val off = addon("off", """{"type":"tv","id":"live","name":"Live"}""", enabled = false)
        assertEquals(SportsWatchResult.NoProviders, find(listOf(movies, off)) { error("not expected") })
        assertTrue(requests.isEmpty())
    }

    @Test
    fun emptyResultsAreReportedAsNoStreams() {
        val result = find(listOf(live("a"))) { page() }.searched()
        assertTrue(result.options.isEmpty())
        assertEquals(listOf("a"), result.searchedAddons)
        assertTrue(result.failedAddons.isEmpty())
    }

    @Test
    fun aSlowOrBrokenAddOnDoesNotHideTheOthers() {
        val result = find(listOf(live("slow"), live("broken"), live("junk"), live("good")), timeoutMs = 300) { url ->
            when {
                "slow.test" in url -> { delay(60_000); page() }
                "broken.test" in url -> throw IOException("HTTP 500")
                "junk.test" in url -> "<html>"
                else -> page(listing("good:1", "49ers vs Chiefs"))
            }
        }.searched()
        assertEquals(listOf("good:1"), result.options.map { it.listingId })
        assertEquals(setOf("slow", "broken", "junk"), result.failedAddons.toSet())
    }

    @Test
    fun invalidStreamAddressesDoNotCountAsSources() {
        val result = find(listOf(live("a")), streams = {
            listOf(stream("not a link"), stream("https://"), stream("rtmp://cdn.test/x"), stream("https://cdn.test/ok.m3u8", "720p HD"))
        }) { page(listing("a:1", "49ers vs Chiefs")) }.searched()
        assertEquals(1, result.options.single().sourceCount)
        assertEquals(listOf("720p HD"), result.options.single().qualities)
    }

    @Test
    fun explicitlyWrongSportStreamIsNotCountedForTheGame() {
        val result = find(listOf(live("a")), streams = {
            listOf(
                StreamItem(name = "Darts tournament live", title = "World Darts", url = "https://cdn.test/darts.m3u8", addonName = "a", addonId = "a"),
                StreamItem(name = "Feed 2", url = "https://cdn.test/generic.m3u8", addonName = "a", addonId = "a")
            )
        }) { page(listing("a:1", "49ers vs Chiefs")) }.searched()
        assertEquals(1, result.options.single().sourceCount)
    }

    @Test
    fun aListingWithNoStreamIsShownAsUnavailableAfterWorkingOnes() {
        val result = find(listOf(live("a"), live("b")), streams = { if (it == "a:1") emptyList() else listOf(stream("https://cdn.test/b.m3u8")) }) { url ->
            page(listing(if ("a.test" in url) "a:1" else "b:1", "49ers vs Chiefs"))
        }.searched()
        assertEquals(listOf("b:1" to 1, "a:1" to 0), result.options.map { it.listingId to it.sourceCount })
    }

    @Test
    fun aListingForThisGameBeatsOneADayOff() {
        val tomorrow = start.plus(1, ChronoUnit.DAYS)
        val result = find(listOf(live("a"))) {
            page(listing("a:1", "49ers vs Chiefs $tomorrow", null), listing("a:2", "49ers vs Chiefs"))
        }.searched()
        assertEquals(listOf("a:2"), result.options.map { it.listingId })
    }

    @Test
    fun usesSearchAndGenresAndSkipsOtherSports() {
        val addon = addon(
            "a",
            """{"type":"tv","id":"nba","name":"NBA"},
               {"type":"tv","id":"find","name":"Search","extra":[{"name":"search","isRequired":true}]},
               {"type":"tv","id":"all","name":"Events","extra":[{"name":"genre","isRequired":true,"options":["NBA","NFL"]}]}"""
        )
        find(listOf(addon)) { page() }
        assertFalse(requests.any { "/nba" in it })
        assertTrue(requests.any { it.endsWith("/catalog/tv/all/genre=NFL.json") })
        assertTrue(requests.any { it.endsWith("/catalog/tv/find/search=Kansas%20City%20Chiefs.json") })
    }

    @Test
    fun addOnsThatCallGamesEventsWorkToo() {
        val addon = addon("a", """{"type":"events","id":"today","name":"Today"}""", "\"events\"")
        val result = find(listOf(addon)) { page(listing("a:1", "49ers vs Chiefs", type = "events")) }.searched()
        assertEquals(listOf("a:1"), result.options.map { it.listingId })
    }

    @Test
    fun aMovieOrAnUnplayableIdIsNeverOffered() {
        val result = find(listOf(live("a"))) {
            page(listing("a:1", "49ers vs Chiefs", type = "movie"), listing("other:1", "49ers vs Chiefs"))
        }.searched()
        assertTrue(result.options.isEmpty())
    }
}
