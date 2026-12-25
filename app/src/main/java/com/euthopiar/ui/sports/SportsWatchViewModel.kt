package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.core.addons.AddonRepository
import com.euthopiar.core.sports.M3uSportsBroadcastMatcher
import com.euthopiar.core.sports.M3uSportsPlaylistParser
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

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
    private val preferences = PreferencesRepository.getInstance(application)
    private val playlistHttpClient = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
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
                val addonResult = resolver.find(event, addons.uiState.value.addons)
                val playlistOptions = loadConfiguredPlaylistOptions(event)
                when {
                    playlistOptions.isEmpty() -> addonResult
                    addonResult is SportsWatchResult.Searched -> addonResult.copy(options = playlistOptions + addonResult.options)
                    else -> SportsWatchResult.Searched(playlistOptions, emptyList(), emptyList())
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("SportsWatchViewModel", "Stream search failed: ${error.message}")
                SportsWatchResult.Searched(emptyList(), emptyList(), emptyList())
            }
            _state.update { it.copy(searching = false, result = result) }
        }

    /**
     * Loads only the playlist URL explicitly saved by the user. Playlist metadata is matched
     * against the event's published broadcast names; no event/team-name guessing is performed.
     */
    private suspend fun loadConfiguredPlaylistOptions(event: TheSportsDbEvent): List<SportsWatchOption> {
        val playlistUrl = preferences.sportsM3uPlaylistUrl.first().trim()
        if (playlistUrl.isBlank()) return emptyList()
        if (playlistUrl.toHttpUrlOrNull() == null) {
            android.util.Log.w("SportsWatchViewModel", "Ignoring invalid M3U playlist URL")
            return emptyList()
        }
        return try {
            val contents = withContext(Dispatchers.IO) {
                val request = Request.Builder().url(playlistUrl).header("Accept", "audio/x-mpegurl, application/vnd.apple.mpegurl, */*").build()
                playlistHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw java.io.IOException("Playlist request returned HTTP ${response.code}")
                    val body = response.body ?: throw java.io.IOException("Playlist response was empty")
                    if (body.contentLength() > MAX_PLAYLIST_BYTES) throw java.io.IOException("Playlist is larger than the 2 MB limit")
                    val output = ByteArrayOutputStream()
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_PLAYLIST_BYTES) throw java.io.IOException("Playlist is larger than the 2 MB limit")
                            output.write(buffer, 0, count)
                        }
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            }
            val channels = M3uSportsPlaylistParser.parse(contents)
            M3uSportsBroadcastMatcher.match(event.broadcasts.map { it.name }, channels).map { channel ->
                SportsWatchOption(
                    listingId = channel.streamUrl,
                    addonName = "M3U playlist",
                    title = channel.name,
                    sourceCount = 1,
                    qualities = emptyList(),
                    dateConfirmed = true,
                    directStreamUrl = channel.streamUrl,
                    directStreamHeaders = channel.headers
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.w("SportsWatchViewModel", "M3U playlist load failed: ${error.message}")
            emptyList()
        }
    }

    private companion object {
        const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
    }
    }
}
