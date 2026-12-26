package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class HomeSportsState(
    val loaded: Boolean = false,
    /** Ticker games: your teams first, then live, upcoming and finished games. */
    val topEvents: List<TheSportsDbEvent> = emptyList(),
    /** The ones among [topEvents] that your teams play in. */
    val favoriteEvents: Set<TheSportsDbEvent> = emptySet()
)

/** Games for the strip at the top of Home, following the "Games shown on Home" settings. */
internal fun HomeSportsState.stripEvents(showLive: Boolean, showUpcoming: Boolean): List<TheSportsDbEvent> =
    topEvents.filter { event ->
        (showLive || !isGameStatusActive(event.status)) && (showUpcoming || !isUpcomingSportsStatus(event.status))
    }

/** Supplies the strip at the top of Home and the Home Sports tab. */
internal class HomeSportsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferencesRepository.getInstance(application)
    private val client = EspnSportsClient()
    private val events = MutableStateFlow<List<TheSportsDbEvent>?>(null)

    val state: StateFlow<HomeSportsState> =
        combine(events, preferences.favoriteSportsTeams) { events, favorites ->
            buildHomeSportsState(events, favorites)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSportsState())

    init {
        viewModelScope.launch { runCatching { preferences.ensureDefaultFavoriteSportsTeam() } }
    }

    /** Refreshes until cancelled: every minute while a game is on, otherwise every ten. */
    suspend fun keepFresh() {
        while (true) {
            try {
                events.value = client.headlineEvents()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep the last known games. A failed first load reports "loaded" with none.
                if (events.value == null) events.value = emptyList()
            }
            val liveNow = events.value.orEmpty().any { isGameStatusActive(it.status) }
            delay(if (liveNow) 60_000L else 600_000L)
        }
    }
}

internal fun buildHomeSportsState(
    events: List<TheSportsDbEvent>?,
    favorites: List<FavoriteSportsTeam>
): HomeSportsState {
    if (events == null) return HomeSportsState()
    fun isFavorite(event: TheSportsDbEvent) = favorites.any { team ->
        (team.sport.isBlank() || team.sport == event.sport) &&
            (sportsTeamsMatch(event.homeTeam, team.name) || sportsTeamsMatch(event.awayTeam, team.name))
    }
    // Favorite teams lead, then games on now, then everything else.
    val live = events.filter { isGameStatusActive(it.status) }
    val upcoming = events.filter { isUpcomingSportsStatus(it.status) }
    val finished = events.filter { isCompletedSportsStatus(it.status) }.reversed()
    val (mine, others) = (live + upcoming + finished).partition(::isFavorite)
    val myGames = mine.take(MAX_FAVORITE_GAMES)
    return HomeSportsState(
        loaded = true,
        topEvents = (myGames + others).take(20),
        favoriteEvents = myGames.toSet()
    )
}

private const val MAX_FAVORITE_GAMES = 6
