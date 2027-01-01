package com.euthopiar.core.addons

import com.euthopiar.core.util.TmdbBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRowsTest {
    private fun catalog(name: String, type: String = "movie", id: String = "top", addon: String = "Catalogs") =
        HomeCatalogDefinition("k", name, name, addon, "https://example.com/manifest.json", type, id, false)

    @Test
    fun `streaming services load with the first screen`() {
        assertEquals(TmdbBridge.INITIAL_PROGRESSIVE_RAIL_COUNT, TmdbBridge.STREAMING_SERVICE_RAILS.size)
        assertEquals(
            listOf("Netflix Shows", "HBO Shows", "Cinemax Shows", "Disney+ Shows"),
            TmdbBridge.PROGRESSIVE_RAIL_DEFINITIONS.take(4).map { it.first }
        )
    }

    @Test
    fun `service rows leave out wrestling and Cinemax late-night series`() {
        val rails = TmdbBridge.STREAMING_SERVICE_RAILS.toMap()
        assertTrue(rails.values.all { "without_keywords=191498" in it })
        assertTrue("vote_count.gte=100" in rails.getValue("Cinemax Shows"))
    }

    @Test
    fun `no row is listed twice`() {
        val titles = TmdbBridge.PROGRESSIVE_RAIL_DEFINITIONS.map { it.first }
        assertEquals(titles.distinct(), titles)
    }

    @Test
    fun `sports rows from add-ons are left off Home`() {
        assertTrue(catalog("Today", type = "tv", addon = "NuvioSports").isSports)
        assertTrue(catalog("NFL", type = "tv").isSports)
        assertTrue(catalog("Live now", type = "events").isSports)
        assertTrue(catalog("Live", type = "tv", id = "live_football").isSports)
    }

    @Test
    fun `movie and show rows from add-ons stay on Home`() {
        assertFalse(catalog("Popular").isSports)
        assertFalse(catalog("Netflix", type = "series").isSports)
        assertFalse(catalog("Transporter Collection").isSports)
        assertFalse(catalog("Local channels", type = "tv").isSports)
    }
}
