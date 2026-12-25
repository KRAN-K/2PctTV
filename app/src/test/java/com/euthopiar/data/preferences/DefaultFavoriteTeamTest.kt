package com.euthopiar.data.preferences

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One ordered scenario per class because the preferences store is shared by the process. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DefaultFavoriteTeamTest {
    private val cowboys = FavoriteSportsTeam("134934", "Dallas Cowboys", "American Football", "NFL", "", null)

    @Test
    fun existingFavoritesAreLeftAlone() = runBlocking {
        val preferences = PreferencesRepository.getInstance(ApplicationProvider.getApplicationContext())
        preferences.setFavoriteSportsTeam(cowboys, true)

        preferences.ensureDefaultFavoriteSportsTeam()

        assertEquals(setOf(cowboys.id), preferences.favoriteSportsTeamIds.first())
        assertEquals(listOf("Dallas Cowboys"), preferences.favoriteSportsTeams.first().map { it.name })
    }
}
