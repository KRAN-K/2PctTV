package com.euthopiar.ui.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

class SportsFeedViewModel(
    private val client: TheSportsDbClient = TheSportsDbClient(),
    private val liveClient: ApiFootballClient = ApiFootballClient(),
    private val americanFootballClient: AmericanFootballClient = AmericanFootballClient()
) : ViewModel() {
    private val _state = MutableStateFlow(SportsFeedState())
    val state: StateFlow<SportsFeedState> = _state

    private var loadJob: Job? = null
    private var liveRefreshJob: Job? = null

    init { loadDate(_state.value.date) }

    fun selectSport(sport: String?) {
        if (_state.value.selectedSport == sport) return
        _state.value = _state.value.copy(selectedSport = sport)
        if (liveRefreshJob?.isActive == true) loadLiveOnce()
        else loadDate(_state.value.date)
    }

    fun loadDate(date: LocalDate = _state.value.date) {
        loadJob?.cancel()
        val sport = _state.value.selectedSport
        _state.value = _state.value.copy(loading = true, date = date, error = null)
        loadJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (sport == "American Football") americanFootballClient.eventsForDate(date)
                    else client.eventsForDate(date.toString(), sport)
                }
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

    fun stopLiveUpdates() {
        liveRefreshJob?.cancel()
        liveRefreshJob = null
    }

    private fun loadLiveOnce() {
        loadJob?.cancel()
        val today = LocalDate.now()
        _state.value = _state.value.copy(loading = true, date = today, error = null)
        loadJob = viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    when (_state.value.selectedSport) {
                        "American Football" -> americanFootballClient.liveEvents()
                        "Soccer" -> liveClient.liveFixtures()
                        else -> client.eventsForDate(LocalDate.now().toString(), _state.value.selectedSport)
                            .filter { isGameStatusActive(it.status) }
                    }
                }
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
    }
}
