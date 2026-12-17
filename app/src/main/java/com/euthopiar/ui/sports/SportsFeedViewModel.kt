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
                            .filter { isActiveSportsStatus(it.status) }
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

internal fun normalizedSportsStatus(status: String?): String = status.orEmpty().trim().lowercase().replace(Regex("\\s+"), " ")

internal fun shouldNotifyGameStarted(previousStatus: String?, currentStatus: String?): Boolean =
    isActiveSportsStatus(currentStatus) && !isActiveSportsStatus(previousStatus)

internal fun isCompletedSportsStatus(status: String?): Boolean {
    val value = normalizedSportsStatus(status)
    return value in setOf("ft", "aet", "pen", "final", "finished", "full time", "ended", "complete", "completed") ||
        value.startsWith("final/") || value.startsWith("final ") || value.contains("finished") || value.contains("full time")
}

internal fun isUpcomingSportsStatus(status: String?): Boolean {
    val value = normalizedSportsStatus(status)
    return value in setOf("", "ns", "not started", "scheduled", "upcoming", "pre-game", "pregame") ||
        value.startsWith("scheduled") || value.startsWith("not started")
}

internal fun isActiveSportsStatus(status: String?): Boolean {
    val value = status.orEmpty().trim().lowercase()
        .replace(Regex("\\s+"), " ")
    if (value.isBlank()) return false

    // Explicit terminal/scheduled states take precedence over broad text matches.
    if (value in setOf(
            "ft", "aet", "pen", "final", "finished", "full time", "ended", "complete",
            "completed", "not started", "scheduled", "postponed", "cancelled", "canceled",
            "abandoned", "suspended"
        )
    ) return false

    return value in setOf(
        "live", "in play", "playing", "in progress", "in-progress",
        "ht", "half time", "halftime", "break", "ot", "overtime"
    ) ||
        value.matches(Regex("^(1h|2h|q[1-4]|p[1-3]|[1-9]th inning|top [1-9]|bottom [1-9])$")) ||
        value.matches(Regex("^(1st|2nd) half$")) ||
        value.matches(Regex("^(1st|2nd|3rd|4th) quarter$")) ||
        value.matches(Regex("^(1st|2nd|3rd) period$")) ||
        value.contains("in progress") ||
        value.contains("live")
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
