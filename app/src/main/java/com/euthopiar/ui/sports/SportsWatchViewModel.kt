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

internal const val FREECATV_PLAYLIST_URL = "https://raw.githubusercontent.com/KRAN-K/freecatv.github.io/main/freecatv.m3u8"

data class SportsWatchState(
    val event: TheSportsDbEvent? = null,
    val searching: Boolean = false,
    /** Null until Watch is pressed. */
    val result: SportsWatchResult? = null,
    val playlistChannels: List<com.euthopiar.core.sports.M3uSportsChannel> = emptyList(),
    val playlistLoading: Boolean = false,
    val playlistError: String? = null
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
    private var playlistLoad: Job? = null
    private val _state = MutableStateFlow(SportsWatchState())
    val state: StateFlow<SportsWatchState> = _state

    fun open(event: TheSportsDbEvent) {
        search?.cancel()
        _state.update { it.copy(event = event, searching = false, result = null) }
    }

    fun close() {
        search?.cancel()
        _state.update { it.copy(event = null, searching = false, result = null) }
    }

    fun refreshPlaylistChannels(urlOverride: String? = null) {
        playlistLoad?.cancel()
        playlistLoad = viewModelScope.launch {
            _state.update { it.copy(playlistLoading = true, playlistError = null) }
            try {
                val configured = urlOverride ?: preferences.sportsM3uPlaylistUrl.first().trim()
                val playlistUrl = configured.ifBlank { FREECATV_PLAYLIST_URL }
                require(playlistUrl.toHttpUrlOrNull() != null) { "Enter a valid HTTP or HTTPS playlist URL." }
                val channels = withContext(Dispatchers.IO) {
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
                        M3uSportsPlaylistParser.filterEnglishOnly(
                            M3uSportsPlaylistParser.parse(output.toString(Charsets.UTF_8.name())),
                            preferences.englishOnlyStreamsEnabled.first()
                        )
                    }
                }
                _state.update { it.copy(playlistChannels = channels, playlistLoading = false, playlistError = null) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(playlistLoading = false, playlistError = error.message ?: "Playlist could not be loaded") }
            }
        }
    }
    fun findStreams() {
        val event = _state.value.event ?: return
        search?.cancel()
        _state.update { it.copy(searching = true, result = null) }
        search = viewModelScope.launch {
            val addonResult = try {
                addons.initialize()
                resolver.find(event, addons.uiState.value.addons)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.w("SportsWatchViewModel", "Add-on stream search failed: ${error.message}")
                SportsWatchResult.NoProviders
            }
            val playlistOptions = loadConfiguredPlaylistOptions(event)
            val result = when {
                playlistOptions.isEmpty() -> addonResult
                addonResult is SportsWatchResult.Searched -> addonResult.copy(options = playlistOptions + addonResult.options)
                else -> SportsWatchResult.Searched(playlistOptions, emptyList(), emptyList())
            }
            _state.update { it.copy(searching = false, result = result) }
        }
    }

    /**
     * Loads only the playlist URL explicitly saved by the user. Playlist metadata is matched
     * against the event's published broadcast names; no event/team-name guessing is performed.
     */
    private suspend fun loadConfiguredPlaylistOptions(event: TheSportsDbEvent): List<SportsWatchOption> {
        val configuredUrl = preferences.sportsM3uPlaylistUrl.first().trim()
        // The default Freecatv playlist is loaded asynchronously for the channel directory.
        // Reuse that cache here; don't make Watch wait on a second external request (or make
        // offline/unit-test sessions depend on GitHub being reachable).
        if (configuredUrl.isBlank()) {
            val cachedChannels = M3uSportsPlaylistParser.filterEnglishOnly(
                _state.value.playlistChannels,
                preferences.englishOnlyStreamsEnabled.first()
            )
            if (cachedChannels.isEmpty()) return emptyList()
            return M3uSportsBroadcastMatcher.match(event.broadcasts.map { it.name }, cachedChannels).map { channel ->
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
        }
        val playlistUrl = configuredUrl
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
            val channels = M3uSportsPlaylistParser.filterEnglishOnly(
                M3uSportsPlaylistParser.parse(contents),
                preferences.englishOnlyStreamsEnabled.first()
            )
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
