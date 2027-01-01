package com.euthopiar.ui.home

import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.util.HomeCategoryChoices
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class HomeRowOrderTest {
    private fun rows(vararg titles: String) = titles.map { CatalogRow(it, emptyList()) }

    private val mine = HomeCategoryChoices(order = listOf("B", "Top 10 today", "A", "My List", "Add-on", "Z"))

    @Test
    fun `a chosen order is kept and Home's own rows sit where they were put`() {
        val ordered = orderHomeRows(rows("A", "New", "B"), mine).map { it.title }
        assertEquals(listOf("B", "A", "New"), ordered)
        val places = placeOwnRows(ordered, mine).toMap()
        assertEquals(1, places["Top 10 today"])
        assertEquals(2, places["My List"])
        assertEquals(listOf(0, 0, 0), placeOwnRows(ordered, HomeCategoryChoices()).map { it.second })
    }

    @Test
    fun `rows below ones still loading wait their turn`() {
        val rows = rows("B", "A", "Add-on")
        assertEquals(listOf("B"), rowsInReach(rows("B", "Add-on"), mine, listOf("A", "Z")).map { it.title })
        assertEquals(3, rowsInReach(rows, mine, emptyList()).size)
        assertEquals(3, rowsInReach(rows, mine, listOf("Z")).size)
    }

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
