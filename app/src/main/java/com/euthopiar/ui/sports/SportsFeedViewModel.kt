package com.euthopiar.ui.sports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SportsFeedState(
    val loading: Boolean = false,
    val date: LocalDate = LocalDate.now(),
    val events: List<TheSportsDbEvent> = emptyList(),
    val error: String? = null
)

class SportsFeedViewModel(
    private val client: TheSportsDbClient = TheSportsDbClient()
) : ViewModel() {
    private val _state = MutableStateFlow(SportsFeedState())
    val state: StateFlow<SportsFeedState> = _state

    init { loadDate(_state.value.date) }

    fun loadDate(date: LocalDate = _state.value.date) {
        _state.value = _state.value.copy(loading = true, date = date, error = null)
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { client.eventsForDate(date.toString()) }
            }.onSuccess { events ->
                _state.value = _state.value.copy(loading = false, events = events, error = null)
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    loading = false,
                    error = error.message ?: "Sports data could not be loaded."
                )
            }
        }
    }

    fun previousDay() = loadDate(_state.value.date.minusDays(1))
    fun nextDay() = loadDate(_state.value.date.plusDays(1))
    fun today() = loadDate(LocalDate.now())
}
