package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.data.preferences.FavoriteSportsTeam
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal data class HomeSportsState(
    val loaded: Boolean = false,
    /** Ticker games: your teams first, then live, upcoming and finished games. */
    val topEvents: List<TheSportsDbEvent> = emptyList(),
    /** Games in the sports chosen for the top of Home, in the same order. */
    val chosenEvents: List<TheSportsDbEvent> = emptyList(),
    /** The games that your teams play in. */
    val favoriteEvents: Set<TheSportsDbEvent> = emptySet()
)

/** Sports that can be chosen for the top of Home, by provider name. */
internal val HOME_SPORTS = listOf("American Football", "Basketball", "Baseball", "Ice Hockey", "Soccer")

/** The chosen sports. Until someone chooses, the ones their favorite teams play. */
internal fun PreferencesRepository.chosenHomeSports(): Flow<Set<String>> =
    combine(sportsOnHome, favoriteSportsTeams) { chosen, favorites ->
        chosen ?: favorites.map(::favoriteTeamSport).toSet()
    }.distinctUntilChanged()

/**
 * Games for the strip at the top of Home, following the "Games shown on Home" settings. With live
 * games on, there are none at all until a chosen sport has a game being played.
 */
internal fun HomeSportsState.stripEvents(showLive: Boolean, showUpcoming: Boolean): List<TheSportsDbEvent> {
    if (showLive && chosenEvents.none { isGameStatusActive(it.status) }) return emptyList()
    return chosenEvents.filter { event ->
        (showLive || !isGameStatusActive(event.status)) && (showUpcoming || !isUpcomingSportsStatus(event.status))
    }
}

/** Supplies the strip at the top of Home and the Home Sports tab. */
internal class HomeSportsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferencesRepository.getInstance(application)
    private val client = EspnSportsClient()
    private val events = MutableStateFlow<List<TheSportsDbEvent>?>(null)

    val state: StateFlow<HomeSportsState> =
        combine(events, preferences.favoriteSportsTeams, preferences.chosenHomeSports()) { events, favorites, chosen ->
            buildHomeSportsState(events, favorites, chosen)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSportsState())

    init {
        viewModelScope.launch { runCatching { preferences.ensureDefaultFavoriteSportsTeam() } }
    }

    /** Refreshes until cancelled: every minute while a game is on, otherwise every ten. */
    suspend fun keepFresh() =
        preferences.chosenHomeSports().collectLatest(::refresh)

    private suspend fun refresh(chosenSports: Set<String>) {
        while (true) {
            try {
                events.value = client.headlineEvents(chosenSports)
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
    chosenSports: Set<String>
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
    val (mine, rest) = (live + upcoming + finished).partition(::isFavorite)
    // A week has dozens of college games. Only the ones being played join, or they would crowd out the rest.
    val others = rest.filter { it.league != EspnLeague.NCAA_FOOTBALL.label || isGameStatusActive(it.status) }
    val myGames = mine.take(MAX_FAVORITE_GAMES)
    val chosen = (myGames + others).filter { it.sport in chosenSports }
    return HomeSportsState(
        loaded = true,
        topEvents = (myGames + others).take(20),
        // Never cut off a live game, or the count on Home would be wrong.
        chosenEvents = chosen.take(maxOf(20, chosen.indexOfLast { isGameStatusActive(it.status) } + 1)),
        favoriteEvents = myGames.toSet()
    )
}

private const val MAX_FAVORITE_GAMES = 6
