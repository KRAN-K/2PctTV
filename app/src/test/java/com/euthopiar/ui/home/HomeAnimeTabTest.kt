package com.euthopiar.ui.home

import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.model.MediaItem
import com.euthopiar.core.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAnimeTabTest {

    @Test
    fun computeHomeTabs_onlyShowsAllMoviesTvAndTrending() {
        val movieRow = CatalogRow(
            title = "Trending Movies",
            items = listOf(MediaItem(id = "1", title = "Dune", url = "tmdb://1", posterUrl = null, type = MediaType.MOVIE))
        )
        val tvRow = CatalogRow(
            title = "Popular TV Shows",
            items = listOf(MediaItem(id = "2", title = "Severance", url = "tmdb://2", posterUrl = null, type = MediaType.TV_SERIES))
        )

        val tabs = computeHomeTabs(listOf(movieRow, tvRow))

        assertEquals(
            listOf(
                HomeFilterTab.ALL,
                HomeFilterTab.MOVIES,
                HomeFilterTab.TV_SHOWS,
                HomeFilterTab.TRENDING
            ),
            tabs
        )
        assertTrue(HomeFilterTab.ANIME !in tabs)
        assertTrue(HomeFilterTab.SPORTS !in tabs)
    }

    @Test
    fun classifyCatalogItem_placesAnimeMoviesInAnimeAndRegularMoviesInMovies() {
        val animeSeries = MediaItem(id = "10", title = "Frieren", url = "tmdb://10", posterUrl = null, type = MediaType.ANIME)
        val animeFilm = MediaItem(id = "11", title = "Spirited Away", url = "tmdb://11", posterUrl = null, type = MediaType.MOVIE)
        val regularFilm = MediaItem(id = "12", title = "Oppenheimer", url = "tmdb://12", posterUrl = null, type = MediaType.MOVIE)

        assertEquals(HomeFilterTab.ANIME, classifyCatalogItem(animeSeries, "Trending Anime Series"))
        assertEquals(HomeFilterTab.ANIME, classifyCatalogItem(animeFilm, "Popular Anime Movies"))
        assertEquals(HomeFilterTab.MOVIES, classifyCatalogItem(regularFilm, "Popular Movies"))
    }
}
