package com.euthopiar.ui.home

import com.euthopiar.core.model.CatalogRow
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class HomeRowOrderTest {
    private fun rows(vararg titles: String) = titles.map { CatalogRow(it, emptyList()) }

    @Test
    fun `streaming services come first and keep their order on every launch`() {
        val rows = rows("Trending Today", "Popular Movies", "Top Rated", "Binge", "Netflix Shows", "HBO Shows", "Cinemax Shows", "Disney+ Shows")
        repeat(20) { seed ->
            val titles = arrangeHomeRows(rows, 2, Random(seed)).map { it.title }
            assertEquals(
                listOf("Netflix Shows", "HBO Shows", "Cinemax Shows", "Disney+ Shows", "Trending Today", "Popular Movies"),
                titles.take(6)
            )
            assertEquals(rows.map { it.title }.toSet(), titles.toSet())
        }
    }
}
