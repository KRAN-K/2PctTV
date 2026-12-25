package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.data.preferences.PreferencesRepository
import java.time.Instant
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
    val live: List<TheSportsDbEvent> = emptyList(),
    /** Games in the next 24 hours for saved teams only. */
    val upcomingForFavorites: List<TheSportsDbEvent> = emptyList()
)

/** Supplies the Home ticker, Home game alerts and the Home Sports tab. */
internal class HomeSportsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferencesRepository.getInstance(application)
    private val client = EspnSportsClient()
    private val events = MutableStateFlow<List<TheSportsDbEvent>?>(null)

    val state: StateFlow<HomeSportsState> =
        combine(events, preferences.favoriteSportsTeams) { events, favorites ->
            buildHomeSportsState(events, favorites, Instant.now())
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
    favorites: List<FavoriteSportsTeam>,
    now: Instant
): HomeSportsState {
    if (events == null) return HomeSportsState()
    fun isFavorite(event: TheSportsDbEvent) = favorites.any { team ->
        (team.sport.isBlank() || team.sport == event.sport) &&
            (sportsTeamsMatch(event.homeTeam, team.name) || sportsTeamsMatch(event.awayTeam, team.name))
    }
    val live = events.filter { isGameStatusActive(it.status) }
    val upcoming = events.filter { isUpcomingSportsStatus(it.status) }
    val finished = events.filter { isCompletedSportsStatus(it.status) }.reversed()
    val ordered = live + upcoming + finished
    val (mine, others) = ordered.partition(::isFavorite)
    val dayAhead = now.plusSeconds(24 * 3600L).toEpochMilli()
    return HomeSportsState(
        loaded = true,
        topEvents = (mine.take(4) + others).take(20),
        live = live,
        upcomingForFavorites = upcoming.filter { event ->
            isFavorite(event) && (event.startEpochMillis ?: Long.MAX_VALUE) <= dayAhead
        }
    )
}
