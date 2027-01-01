package com.euthopiar.core.util

import com.euthopiar.core.model.ContentRegionPreset
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCategoriesTest {
    private val asked = mutableListOf<String>()

    private fun server(code: Int = 200, answer: (String) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(answer(url).toResponseBody()).build()
    }.build()

    private fun create(request: CategoryRequest, code: Int = 200, answer: (String) -> String) =
        runBlocking { TmdbBridge.createCategory(request, server(code, answer), "https://titles.test/3") }

    @After
    fun reset() {
        TmdbBridge.homeCategories = HomeCategoryChoices()
        TmdbBridge.clearHomeCatalogCache()
    }

    @Test
    fun `a category is named after its choices`() {
        val request = CategoryRequest(genre = CategoryGenre.COMEDY, service = CategoryService.NETFLIX, decade = 1980)
        assertEquals("1980s Comedy Movies on Netflix", request.title())
        assertEquals("Christmas Shows", CategoryRequest(tv = true, topic = " christmas ").title())
        assertEquals("Date night", request.copy(name = " Date night ").title())
    }

    @Test
    fun `a topic is looked up and the result is checked`() {
        val made = create(CategoryRequest(topic = "Christmas")) {
            if ("/search/keyword" in it) """{"results":[{"id":5570,"name":"christmas tree"},{"id":207317,"name":"christmas"}]}""" else """{"results":[{"id":771}]}"""
        }!!
        assertEquals("Christmas Movies", made.title)
        assertTrue("with_keywords=207317" in made.path)
        assertTrue(made.path.startsWith("/discover/movie?"))
    }

    @Test
    fun `an actor works for movies only`() {
        val answer = { url: String ->
            when {
                "/search/keyword" in url -> """{"results":[]}"""
                "/search/person" in url -> """{"results":[{"id":31,"name":"Tom Hanks"}]}"""
                else -> """{"results":[{"id":13}]}"""
            }
        }
        assertTrue("with_cast=31" in create(CategoryRequest(topic = "tom hanks"), answer = answer)!!.path)
        assertNull(create(CategoryRequest(tv = true, topic = "tom hanks"), answer = answer))
    }

    @Test
    fun `nothing found gives no category and a broken server is an error`() {
        assertNull(create(CategoryRequest(decade = 1950)) { """{"results":[]}""" })
        assertTrue(runCatching { create(CategoryRequest(decade = 1950), code = 500) { "" } }.isFailure)
    }

    @Test
    fun `Home loads the added row and skips the ones turned off`() {
        TmdbBridge.homeCategories = HomeCategoryChoices(
            hidden = setOf("Netflix Shows", "Popular Movies"),
            custom = listOf(CustomCategory("Mine", "/discover/movie?with_genres=27"))
        )
        val rows = runBlocking { TmdbBridge.fetchHomeCatalog(server { """{"results":[{"id":1,"title":"A"}]}""" }) }.map { it.title }
        assertTrue("Mine" in rows)
        assertTrue("HBO Shows" in rows)
        assertFalse("Netflix Shows" in rows)
        assertFalse("Popular Movies" in rows)
        assertFalse(asked.any { "with_networks=213" in it })
        // The next service moves up into the free place.
        assertTrue("Apple TV+ Shows" in rows)
    }

    @Test
    fun `the default region shows streaming services on the first screen`() {
        val preset = ContentRegionPreset.fromId(null)
        val rows = runBlocking { TmdbBridge.fetchHomeCatalog(server { """{"results":[{"id":1,"title":"A"}]}""" }, preset) }.map { it.title }
        assertTrue(rows.containsAll(listOf("Netflix Shows", "HBO Shows", "Cinemax Shows", "Disney+ Shows", "Popular Movies")))
        // The region's own later rows are kept; they load while scrolling.
        val all = TmdbBridge.buildRegionalCoreFeeds(preset, "", "").map { it.title }
        assertTrue((rows + TmdbBridge.rails(preset).map { it.first }).containsAll(all))
    }

    @Test
    fun `the list of built-in rows has no repeats`() {
        ContentRegionPreset.entries.forEach { preset ->
            val titles = builtInHomeCategories(preset)
            assertTrue(titles.isNotEmpty())
            assertEquals(titles.distinct(), titles)
        }
    }
}
