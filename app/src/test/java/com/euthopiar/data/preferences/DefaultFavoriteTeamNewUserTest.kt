package com.euthopiar.data.preferences

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DefaultFavoriteTeamNewUserTest {
    @Test
    fun newUsersStartWithThe49ersAndCanRemoveThemForGood() = runBlocking {
        val preferences = PreferencesRepository.getInstance(ApplicationProvider.getApplicationContext())
        preferences.ensureDefaultFavoriteSportsTeam()
        val seeded = preferences.favoriteSportsTeams.first().single()
        assertEquals("San Francisco 49ers", seeded.name)

        preferences.setFavoriteSportsTeam(seeded, false)
        preferences.ensureDefaultFavoriteSportsTeam()
        assertTrue(preferences.favoriteSportsTeamIds.first().isEmpty())
    }
}
