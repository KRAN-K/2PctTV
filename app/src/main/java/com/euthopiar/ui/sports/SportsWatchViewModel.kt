package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.core.addons.AddonRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SportsWatchState(
    val event: TheSportsDbEvent? = null,
    val searching: Boolean = false,
    /** Null until Watch is pressed. */
    val result: SportsWatchResult? = null
)

/** Holds the open game and its search results, so both are still there after leaving the player. */
class SportsWatchViewModel(application: Application) : AndroidViewModel(application) {
    private val addons = AddonRepository.getInstance(application)
    private val resolver = SportsStreamResolver()
    private var search: Job? = null
    private val _state = MutableStateFlow(SportsWatchState())
    val state: StateFlow<SportsWatchState> = _state

    fun open(event: TheSportsDbEvent) {
        search?.cancel()
        _state.value = SportsWatchState(event)
    }

    fun close() {
        search?.cancel()
        _state.value = SportsWatchState()
    }

    fun findStreams() {
        val event = _state.value.event ?: return
        search?.cancel()
        _state.update { it.copy(searching = true, result = null) }
        search = viewModelScope.launch {
            val result = try {
                addons.initialize()
                resolver.find(event, addons.uiState.value.addons)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("SportsWatchViewModel", "Stream search failed: ${error.message}")
                SportsWatchResult.Searched(emptyList(), emptyList(), emptyList())
            }
            _state.update { it.copy(searching = false, result = result) }
        }
    }
}
