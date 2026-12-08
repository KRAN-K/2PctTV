package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CancellationException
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
    val selectedTeam: SportsTeamProfile? = null,
    val teamRoster: List<SportsPlayer> = emptyList(),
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

    init {
        viewModelScope.launch {
            preferences.favoriteSportsTeamIds.collect { ids ->
                _state.value = _state.value.copy(favoriteTeamIds = ids)
            }
        }
    }

    fun searchTeams(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _state.value = _state.value.copy(teams = emptyList(), searching = false, error = null)
            return
        }
        _state.value = _state.value.copy(searching = true, error = null)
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
            teamDetailsLoading = true,
            teamDetailsError = null
        )
        teamDetailsJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val details = client.teamDetails(teamId)
                        ?: throw IllegalStateException("Team details are not available.")
                    details to client.teamRoster(teamId)
                }
            }.onSuccess { (details, roster) ->
                _state.value = _state.value.copy(
                    selectedTeam = details,
                    teamRoster = roster,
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

    fun closeTeam() {
        teamDetailsJob?.cancel()
        _state.value = _state.value.copy(
            selectedTeam = null,
            teamRoster = emptyList(),
            teamDetailsLoading = false,
            teamDetailsError = null
        )
    }

    fun setFavorite(teamId: String, favorite: Boolean) {
        viewModelScope.launch {
            runCatching { preferences.setFavoriteSportsTeam(teamId, favorite) }
                .onFailure { error ->
                    _state.value = _state.value.copy(error = error.message ?: "Could not update favorite.")
                }
        }
    }
}
