package com.euthopiar.core.sports

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.net.URI

/** Parses remote sports repository metadata without loading or executing provider code. */
object SportsRepositoryManifestParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    fun parse(rawJson: String, repositoryUrl: String): Result<SportsRepositoryManifest> = runCatching {
        require(rawJson.isNotBlank()) { "Sports repository manifest is empty" }
        require(rawJson.length <= MAX_MANIFEST_BYTES) { "Sports repository manifest is too large" }
        require(isSecureRepositoryUrl(repositoryUrl)) { "Repository URL must use HTTPS" }

        val manifest = json.decodeFromString<SportsRepositoryManifest>(rawJson)
        require(manifest.schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported sports repository schema: ${manifest.schemaVersion}"
        }
        require(ID_PATTERN.matches(manifest.id)) { "Invalid repository ID" }
        require(manifest.name.isNotBlank()) { "Repository name is required" }
        require(manifest.plugins.size <= MAX_PLUGINS) { "Repository contains too many plugins" }

        val ids = mutableSetOf<String>()
        manifest.plugins.forEach { plugin ->
            require(ID_PATTERN.matches(plugin.id)) { "Invalid sports plugin ID: ${plugin.id}" }
            require(ids.add(plugin.id.lowercase())) { "Duplicate sports plugin ID: ${plugin.id}" }
            require(plugin.name.isNotBlank()) { "Sports plugin name is required" }
            require(plugin.version.isNotBlank()) { "Sports plugin version is required" }
            require(isAllowedApiBaseUrl(plugin.apiBaseUrl)) {
                "Plugin API URL must use HTTPS or a local/private HTTP address: ${plugin.id}"
            }
            require(isSafeHealthCheckPath(plugin.healthCheckPath)) {
                "Plugin health-check path must be a safe absolute path: ${plugin.id}"
            }
            require(plugin.sports.size <= MAX_TAGS && plugin.leagues.size <= MAX_TAGS) {
                "Plugin metadata contains too many sport or league tags"
            }
        }
        manifest
    }.recoverCatching { error ->
        if (error is SerializationException) {
            throw IllegalArgumentException("Invalid sports repository manifest: ${error.message}", error)
        }
        throw error
    }

    private fun isSecureRepositoryUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun isAllowedApiBaseUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        val host = uri.host ?: return@runCatching false
        if (uri.userInfo != null || uri.scheme !in setOf("https", "http")) return@runCatching false
        if (uri.scheme == "https") return@runCatching true
        isLocalOrPrivateHost(host)
    }.getOrDefault(false)

    private fun isSafeHealthCheckPath(value: String): Boolean = runCatching {
        val uri = URI(value)
        value.startsWith("/") && !value.startsWith("//") &&
            !uri.isAbsolute && uri.rawQuery == null && uri.rawFragment == null &&
            uri.userInfo == null && uri.path.split("/").none { it == "." || it == ".." }
    }.getOrDefault(false)

    private fun isLocalOrPrivateHost(host: String): Boolean {
        if (host.equals("localhost", ignoreCase = true) || host.endsWith(".local", ignoreCase = true)) return true
        val octets = host.split(".").mapNotNull { it.toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        val (a, b) = octets
        return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
            (a == 100 && b in 64..127) || a == 127
    }

    private const val SUPPORTED_SCHEMA_VERSION = 1
    private const val MAX_MANIFEST_BYTES = 256 * 1024
    private const val MAX_PLUGINS = 100
    private const val MAX_TAGS = 100
    private val ID_PATTERN = Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,79}")
}
