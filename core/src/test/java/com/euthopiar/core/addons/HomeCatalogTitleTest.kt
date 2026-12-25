package com.euthopiar.core.addons

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeCatalogTitleTest {
    @Test
    fun removesUnitedStatesQualifierFromSectionName() {
        assertEquals("Movies", formatHomeCatalogTitle("United States Movies", "movie"))
    }

    @Test
    fun removesStandaloneUsQualifierFromSectionName() {
        assertEquals("Movies", formatHomeCatalogTitle("US Movies", "movie"))
    }

    @Test
    fun removesUsQualifierWithoutChangingTheCatalogType() {
        assertEquals("Popular (Series)", formatHomeCatalogTitle("US Popular", "series"))
    }

    @Test
    fun preservesNamesThatContainUsAsPartOfAnotherWord() {
        assertEquals("Australia Movies", formatHomeCatalogTitle("Australia Movies", "movie"))
    }

    @Test
    fun preservesTheWordUsInsideRealTitles() {
        assertEquals("The Last of Us (Series)", formatHomeCatalogTitle("The Last of Us", "series"))
    }

    @Test
    fun removesLeftoverBracketsAndPrepositions() {
        assertEquals("Netflix (Movies)", formatHomeCatalogTitle("Netflix (US)", "movie"))
        assertEquals("Trending (Movies)", formatHomeCatalogTitle("Trending in the United States", "movie"))
        assertEquals("Movies", formatHomeCatalogTitle("US", "movie"))
    }
}
