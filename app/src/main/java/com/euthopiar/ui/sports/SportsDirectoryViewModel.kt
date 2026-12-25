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
    private val espnClient = EspnSportsClient()
    private var espnRoster: Map<String, SportsPlayerProfile> = emptyMap()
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
            runCatching { findTeams(query) }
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

    /** Lists every NFL team so one can be picked without typing. */
    fun browseNflTeams() {
        searchJob?.cancel()
        _state.value = _state.value.copy(searching = true, teams = emptyList(), error = null)
        searchJob = viewModelScope.launch {
            runCatching { espnClient.teams(EspnLeague.NFL).map(::withSavedId) }
                .onSuccess { teams -> _state.value = _state.value.copy(searching = false, teams = teams) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.value = _state.value.copy(
                        searching = false,
                        error = error.message ?: "Teams could not be loaded."
                    )
                }
        }
    }

    private suspend fun findTeams(query: String): List<SportsTeam> {
        val found = try {
            espnClient.searchTeams(query)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }
        // The second directory covers leagues ESPN's team lists leave out.
        return found.ifEmpty { withContext(Dispatchers.IO) { client.searchTeams(query) } }.map(::withSavedId)
    }

    /** Reuses the ID a team was saved under, so one team never becomes two favorites. */
    private fun withSavedId(team: SportsTeam): SportsTeam =
        _state.value.favoriteTeams.firstOrNull { saved ->
            (saved.sport.isBlank() || saved.sport == team.sport) &&
                (saved.league.isBlank() || saved.league.equals(team.league, true)) &&
                sportsTeamsMatch(saved.name, team.name)
        }?.let { team.copy(id = it.id) } ?: team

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

    fun openTeam(teamId: String, name: String, sport: String, league: String) {
        teamDetailsJob?.cancel()
        espnRoster = emptyMap()
        _state.value = _state.value.copy(
            selectedTeam = null,
            teamRoster = emptyList(),
            teamUpcomingEvents = emptyList(),
            teamRecentEvents = emptyList(),
            teamDetailsLoading = true,
            teamDetailsError = null
        )
        teamDetailsJob = viewModelScope.launch {
            try {
                val espnId = espnTeamId(teamId, name, sport, league)
                if (espnId != null) loadEspnTeam(teamId, espnId) else loadDirectoryTeam(teamId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    teamDetailsLoading = false,
                    teamDetailsError = error.message ?: "Team details could not be loaded."
                )
            }
        }
    }

    private suspend fun espnTeamId(teamId: String, name: String, sport: String, league: String): String? {
        if (EspnSportsClient.isEspnTeamId(teamId)) return teamId
        return try {
            espnClient.findTeam(name, sport, league)?.id
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun loadEspnTeam(savedId: String, espnId: String) {
        val page = espnClient.teamPage(espnId)
        _state.value = _state.value.copy(
            selectedTeam = page.profile.copy(id = savedId),
            teamUpcomingEvents = page.upcoming,
            teamRecentEvents = page.recent,
            teamDetailsLoading = false
        )
        // The roster is the slowest part and optional, so it fills in after the profile opens.
        val roster = optional { espnClient.teamRoster(espnId) }
        espnRoster = roster.associateBy { it.id }
        _state.value = _state.value.copy(
            teamRoster = roster.map { SportsPlayer(it.id, it.name, it.position, it.nationality, it.number) }
        )
    }

    private suspend fun loadDirectoryTeam(teamId: String) = coroutineScope {
        val upcoming = async(Dispatchers.IO) { optional { client.teamEvents(teamId, upcoming = true) } }
        val recent = async(Dispatchers.IO) { optional { client.teamEvents(teamId, upcoming = false) } }
        val roster = async(Dispatchers.IO) { optional { client.teamRoster(teamId) } }
        val details = withContext(Dispatchers.IO) { client.teamDetails(teamId) }
            ?: throw IllegalStateException("Team details are not available.")
        _state.value = _state.value.copy(selectedTeam = details, teamDetailsLoading = false)
        _state.value = _state.value.copy(
            teamUpcomingEvents = upcoming.await(),
            teamRecentEvents = recent.await(),
            teamRoster = roster.await()
        )
    }

    private suspend fun <T> optional(load: suspend () -> List<T>): List<T> = try {
        load()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        emptyList()
    }

    fun openPlayer(playerId: String) {
        playerProfileJob?.cancel()
        espnRoster[playerId]?.let { player ->
            _state.value = _state.value.copy(
                selectedPlayer = player, playerProfileLoading = false, playerProfileError = null
            )
            return
        }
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
