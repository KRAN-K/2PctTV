package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.data.preferences.FavoriteSportsTeam
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SportsDirectoryState(
    val searching: Boolean = false,
    val teams: List<SportsTeam> = emptyList(),
    val standingsLoading: Boolean = false,
    val standings: List<SportsStanding> = emptyList(),
    val favoriteTeamIds: Set<String> = emptySet(),
    val favoriteTeams: List<FavoriteSportsTeam> = emptyList(),
    val selectedTeam: SportsTeamProfile? = null,
    val teamRoster: List<SportsPlayer> = emptyList(),
    val selectedPlayer: SportsPlayerProfile? = null,
    val selectedEvent: SportsEventDetails? = null,
    val eventDetailsLoading: Boolean = false,
    val eventDetailsError: String? = null,
    val playerProfileLoading: Boolean = false,
    val playerProfileError: String? = null,
    val teamUpcomingEvents: List<TheSportsDbEvent> = emptyList(),
    val teamRecentEvents: List<TheSportsDbEvent> = emptyList(),
    val teamDetailsLoading: Boolean = false,
    val teamDetailsError: String? = null,
    val error: String? = null,
    val standingsError: String? = null
)

class SportsDirectoryViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferencesRepository.getInstance(application)
    private val client = TheSportsDbDirectoryClient()
    private val _state = MutableStateFlow(SportsDirectoryState())
    val state: StateFlow<SportsDirectoryState> = _state

    private var searchJob: Job? = null
    private var standingsJob: Job? = null
    private var teamDetailsJob: Job? = null
    private var playerProfileJob: Job? = null
    private var eventDetailsJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching { preferences.ensureDefaultFavoriteSportsTeam() }
                .onFailure { error ->
                    android.util.Log.w("SportsDirectoryViewModel", "Could not seed default favorite team: ${error.message}")
                }
        }
        viewModelScope.launch {
            preferences.favoriteSportsTeamIds.collect { ids ->
                _state.value = _state.value.copy(favoriteTeamIds = ids)
            }
        }
        viewModelScope.launch {
            preferences.favoriteSportsTeams.collect { teams ->
                _state.value = _state.value.copy(favoriteTeams = teams)
            }
        }
    }

    fun searchTeams(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.value = _state.value.copy(teams = emptyList(), searching = false, error = null)
            return
        }
        _state.value = _state.value.copy(searching = true, teams = emptyList(), error = null)
        searchJob = viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { client.searchTeams(query) } }
                .onSuccess { teams ->
                    _state.value = _state.value.copy(searching = false, teams = teams, error = null)
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = _state.value.copy(
                        searching = false,
                        error = error.message ?: "Team search failed."
                    )
                }
        }
    }

    fun loadStandings(leagueId: String) {
        standingsJob?.cancel()
        _state.value = _state.value.copy(standingsLoading = true, standingsError = null)
        standingsJob = viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { client.leagueTable(leagueId.trim()) } }
                .onSuccess { table ->
                    _state.value = _state.value.copy(
                        standingsLoading = false,
                        standings = table,
                        standingsError = null
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = _state.value.copy(
                        standingsLoading = false,
                        standingsError = error.message ?: "League table could not be loaded."
                    )
                }
        }
    }

    fun openTeam(teamId: String) {
        teamDetailsJob?.cancel()
        _state.value = _state.value.copy(
            selectedTeam = null,
            teamRoster = emptyList(),
            teamUpcomingEvents = emptyList(),
            teamRecentEvents = emptyList(),
            teamDetailsLoading = true,
            teamDetailsError = null
        )
        teamDetailsJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    coroutineScope {
                        val detailsTask = async { client.teamDetails(teamId) }
                        val rosterTask = async { client.teamRoster(teamId) }
                        val upcomingTask = async {
                            runCatching { client.teamEvents(teamId, upcoming = true) }.getOrDefault(emptyList())
                        }
                        val recentTask = async {
                            runCatching { client.teamEvents(teamId, upcoming = false) }.getOrDefault(emptyList())
                        }
                        val details = detailsTask.await()
                            ?: throw IllegalStateException("Team details are not available.")
                        Triple(details, rosterTask.await(), upcomingTask.await() to recentTask.await())
                    }
                }
            }.onSuccess { (details, roster, schedules) ->
                _state.value = _state.value.copy(
                    selectedTeam = details,
                    teamRoster = roster,
                    teamUpcomingEvents = schedules.first,
                    teamRecentEvents = schedules.second,
                    teamDetailsLoading = false,
                    teamDetailsError = null
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(
                    teamDetailsLoading = false,
                    teamDetailsError = error.message ?: "Team details could not be loaded."
                )
            }
        }
    }

    fun openPlayer(playerId: String) {
        playerProfileJob?.cancel()
        _state.value = _state.value.copy(selectedPlayer = null, playerProfileLoading = true, playerProfileError = null)
        playerProfileJob = viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { client.playerDetails(playerId) } }
                .onSuccess { player ->
                    _state.value = _state.value.copy(
                        selectedPlayer = player,
                        playerProfileLoading = false,
                        playerProfileError = if (player == null) "Player details are not available from the free provider." else null
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = _state.value.copy(
                        playerProfileLoading = false,
                        playerProfileError = error.message ?: "Player profile could not be loaded."
                    )
                }
        }
    }

    fun openEvent(eventId: String) {
        eventDetailsJob?.cancel()
        _state.value = _state.value.copy(
            selectedEvent = null,
            eventDetailsLoading = true,
            eventDetailsError = null
        )
        eventDetailsJob = viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { client.eventDetails(eventId) } }
                .onSuccess { event ->
                    _state.value = _state.value.copy(
                        selectedEvent = event,
                        eventDetailsLoading = false,
                        eventDetailsError = if (event == null) "Event details are not available from the free provider." else null
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = _state.value.copy(
                        eventDetailsLoading = false,
                        eventDetailsError = error.message ?: "Event details could not be loaded."
                    )
                }
        }
    }

    fun closeEvent() {
        eventDetailsJob?.cancel()
        _state.value = _state.value.copy(
            selectedEvent = null,
            eventDetailsLoading = false,
            eventDetailsError = null
        )
    }

    fun closePlayer() {
        playerProfileJob?.cancel()
        _state.value = _state.value.copy(selectedPlayer = null, playerProfileLoading = false, playerProfileError = null)
    }
    fun closeTeam() {
        teamDetailsJob?.cancel()
        playerProfileJob?.cancel()
        eventDetailsJob?.cancel()
        _state.value = _state.value.copy(
            selectedTeam = null,
            selectedPlayer = null,
            playerProfileLoading = false,
            playerProfileError = null,
            teamRoster = emptyList(),
            teamUpcomingEvents = emptyList(),
            teamRecentEvents = emptyList(),
            teamDetailsLoading = false,
            teamDetailsError = null
        )
    }

    fun setFavorite(team: SportsTeam, favorite: Boolean) {
        viewModelScope.launch {
            val savedTeam = FavoriteSportsTeam(
                id = team.id,
                name = team.name,
                sport = team.sport,
                league = team.league,
                country = team.country,
                badgeUrl = team.badgeUrl
            )
            runCatching { preferences.setFavoriteSportsTeam(savedTeam, favorite) }
                .onFailure { error ->
                    _state.value = _state.value.copy(error = error.message ?: "Could not update favorite.")
                }
        }
    }
}
