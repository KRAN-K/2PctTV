package com.euthopiar.ui.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SportsFeedState(
    val loading: Boolean = false,
    val date: LocalDate = LocalDate.now(),
    val events: List<TheSportsDbEvent> = emptyList(),
    // The first visible category is Football (American Football in provider IDs).
    // Start there explicitly so the initial feed, Live view, and selected chip agree.
    val selectedSport: String? = "American Football",
    val error: String? = null
)

class SportsFeedViewModel internal constructor(
    private val client: TheSportsDbClient,
    private val liveClient: ApiFootballClient = ApiFootballClient(),
    private val espnClient: EspnSportsClient = EspnSportsClient()
) : ViewModel() {
    constructor() : this(TheSportsDbClient())

    private val _state = MutableStateFlow(SportsFeedState())
    val state: StateFlow<SportsFeedState> = _state

    private var loadJob: Job? = null
    private var liveRefreshJob: Job? = null

    init { loadDate(_state.value.date) }

    fun selectSport(sport: String?) {
        if (_state.value.selectedSport == sport) return
        // Drop the previous sport's games so they never appear under the new heading.
        _state.value = _state.value.copy(selectedSport = sport, events = emptyList())
        if (liveRefreshJob?.isActive == true) loadLiveOnce()
        else loadDate(_state.value.date)
    }

    fun loadDate(date: LocalDate = _state.value.date) {
        loadJob?.cancel()
        val sport = _state.value.selectedSport
        val shown = if (date == _state.value.date) _state.value.events else emptyList()
        _state.value = _state.value.copy(loading = shown.isEmpty(), date = date, events = shown, error = null)
        loadJob = viewModelScope.launch {
            runCatching {
                eventsForDate(sport, date)
            }.onSuccess { events ->
                _state.value = _state.value.copy(loading = false, events = events, error = null)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(
                    loading = false,
                    error = error.message ?: "Sports data could not be loaded."
                )
            }
        }
    }

    /** Keep the selected sport when opening the live feed. */
    fun startLiveUpdates() {
        if (liveRefreshJob?.isActive == true) return
        loadLiveOnce()
        liveRefreshJob = viewModelScope.launch {
            while (isActive) {
                delay(LIVE_REFRESH_INTERVAL_MS)
                loadLiveOnce()
            }
        }
    }

    /** Returns from the live feed to the full day, which the live feed had replaced. */
    fun showSchedule() {
        if (liveRefreshJob == null) return
        stopLiveUpdates()
        loadDate(_state.value.date)
    }

    /** Updates scores in the full-day view while one of today's games is being played. */
    fun refreshScoresIfPlaying() {
        val current = _state.value
        if (liveRefreshJob != null || current.date != LocalDate.now()) return
        if (current.events.any { isGameStatusActive(it.status) }) loadDate(current.date)
    }

    fun retry() {
        if (liveRefreshJob != null) loadLiveOnce() else loadDate()
    }

    fun stopLiveUpdates() {
        liveRefreshJob?.cancel()
        liveRefreshJob = null
    }

    private fun loadLiveOnce() {
        loadJob?.cancel()
        val today = LocalDate.now()
        // Keep current scores on screen during the once-a-minute refresh.
        val shown = _state.value.events.filter { isGameStatusActive(it.status) }
        _state.value = _state.value.copy(loading = shown.isEmpty(), date = today, events = shown, error = null)
        loadJob = viewModelScope.launch {
            runCatching {
                liveEvents(_state.value.selectedSport)
            }.onSuccess { events ->
                _state.value = _state.value.copy(loading = false, events = events, error = null)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(
                    loading = false,
                    events = emptyList(),
                    error = error.message ?: "Live scores could not be loaded."
                )
            }
        }
    }

    private suspend fun eventsForDate(sport: String?, date: LocalDate): List<TheSportsDbEvent> = when {
        sport == null -> allSports { eventsForDate(it, date) }
        EspnLeague.covers(sport) -> espnClient.eventsForDate(sport, date)
        else -> withContext(Dispatchers.IO) { client.eventsForLocalDate(date, sport) }
    }

    private suspend fun liveEvents(sport: String?): List<TheSportsDbEvent> = when {
        sport == null -> allSports { liveEvents(it) }
        sport == "Soccer" -> try {
            espnClient.liveEvents(sport)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // The hosted sports server is only a backup; soccer must not depend on it.
            withContext(Dispatchers.IO) { runCatching { liveClient.liveFixtures() }.getOrElse { throw error } }
        }
        EspnLeague.covers(sport) -> espnClient.liveEvents(sport)
        else -> withContext(Dispatchers.IO) { client.eventsForLocalDate(LocalDate.now(), sport) }
            .filter { isGameStatusActive(it.status) }
    }

    /** Loads every sport at once, football first. Fails only when no sport could be loaded. */
    private suspend fun allSports(
        load: suspend (String) -> List<TheSportsDbEvent>
    ): List<TheSportsDbEvent> = coroutineScope {
        val results = SPORTS.map { sport -> async { runCatching { load(sport) } } }.awaitAll()
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
        results.flatMap { it.getOrDefault(emptyList()) }
    }

    fun previousDay() = loadDate(_state.value.date.minusDays(1))
    fun nextDay() = loadDate(_state.value.date.plusDays(1))
    fun today() = loadDate(LocalDate.now())

    override fun onCleared() {
        stopLiveUpdates()
        loadJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val LIVE_REFRESH_INTERVAL_MS = 60_000L

        /** Provider names in display order. Football is always first. */
        val SPORTS = listOf(
            "American Football", "Basketball", "Baseball", "Ice Hockey", "Soccer", "Tennis", "Motorsport"
        )
    }
}
