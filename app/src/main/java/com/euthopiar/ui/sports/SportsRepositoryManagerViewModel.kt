package com.euthopiar.ui.sports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.euthopiar.core.sports.SportsRepositoryManifest
import com.euthopiar.core.sports.SportsRepositoryManifestParser
import com.euthopiar.data.preferences.PreferencesRepository
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SportsRepositoryEntry(
    val url: String,
    val manifest: SportsRepositoryManifest? = null,
    val error: String? = null,
    val checking: Boolean = false
)

class SportsRepositoryManagerViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = PreferencesRepository.getInstance(application)
    val repositoryUrls: StateFlow<Set<String>> = preferences.sportsRepositoryUrls
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _entries = kotlinx.coroutines.flow.MutableStateFlow<Map<String, SportsRepositoryEntry>>(emptyMap())
    val entries: StateFlow<Map<String, SportsRepositoryEntry>> = _entries
    val installedProviders: StateFlow<Set<String>> = preferences.installedSportsProviders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun installProvider(repositoryUrl: String, pluginId: String) {
        viewModelScope.launch { preferences.installSportsProvider(providerKey(repositoryUrl, pluginId)) }
    }

    fun uninstallProvider(repositoryUrl: String, pluginId: String) {
        viewModelScope.launch { preferences.uninstallSportsProvider(providerKey(repositoryUrl, pluginId)) }
    }

    fun providerKey(repositoryUrl: String, pluginId: String): String = "$repositoryUrl|$pluginId"

    private val _busy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    init {
        viewModelScope.launch {
            repositoryUrls.collect { urls ->
                urls.forEach { url -> if (!_entries.value.containsKey(url)) refresh(url) }
                _entries.value = _entries.value.filterKeys { it in urls }
            }
        }
    }

    fun addRepository(rawUrl: String) {
        val url = rawUrl.trim()
        viewModelScope.launch {
            _busy.value = true
            try {
                require(isHttpsUrl(url)) { "Enter a valid HTTPS manifest URL." }
                _entries.value = _entries.value + (url to SportsRepositoryEntry(url, checking = true))
                val raw = withContext(Dispatchers.IO) { downloadManifest(url) }
                val parsed = SportsRepositoryManifestParser.parse(raw, url).getOrThrow()
                _entries.value = _entries.value + (url to SportsRepositoryEntry(url, manifest = parsed))
                preferences.addSportsRepositoryUrl(url)
            } catch (error: Exception) {
                _entries.value = _entries.value + (url to SportsRepositoryEntry(url, error = error.message ?: "Unable to add repository"))
            } finally {
                _busy.value = false
            }
        }
    }

    fun refresh(url: String) {
        viewModelScope.launch {
            _entries.value = _entries.value + (url to SportsRepositoryEntry(url, checking = true))
            try {
                val raw = withContext(Dispatchers.IO) { downloadManifest(url) }
                val manifest = SportsRepositoryManifestParser.parse(raw, url).getOrThrow()
                _entries.value = _entries.value + (url to SportsRepositoryEntry(url, manifest = manifest))
            } catch (error: Exception) {
                _entries.value = _entries.value + (url to SportsRepositoryEntry(url, error = error.message ?: "Repository check failed"))
            }
        }
    }

    fun removeRepository(url: String) {
        viewModelScope.launch {
            preferences.removeSportsRepositoryUrl(url)
            _entries.value = _entries.value - url
        }
    }

    private fun isHttpsUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun downloadManifest(value: String): String {
        require(isHttpsUrl(value)) { "Repository URL must use HTTPS." }
        val connection = URL(value).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            connection.connect()
            require(connection.responseCode in 200..299) { "Repository returned HTTP ${connection.responseCode}." }
            val declaredLength = connection.contentLengthLong
            require(declaredLength < 0 || declaredLength <= MAX_MANIFEST_BYTES) { "Manifest is too large." }
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_MANIFEST_BYTES) { "Manifest is too large." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_MANIFEST_BYTES = 256 * 1024
    }
}
