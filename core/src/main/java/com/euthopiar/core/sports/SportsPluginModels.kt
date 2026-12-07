package com.euthopiar.core.sports

import kotlinx.serialization.Serializable

/**
 * Sports plugins are API adapters, not executable Android/JavaScript bundles.
 * This domain is intentionally separate from movie/TV PluginManifest.
 */
@Serializable
enum class SportsCapability {
    LIVE_SCORES,
    SCHEDULES,
    LEAGUES,
    TEAMS,
    ROSTERS,
    STANDINGS,
    PLAYER_STATS,
    TEAM_STATS,
    REPLAYS,
    NEWS,
    AUTHORIZED_STREAMS,
    NOTIFICATIONS
}

@Serializable
data class SportsPluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val apiBaseUrl: String,
    val sports: List<String> = emptyList(),
    val leagues: List<String> = emptyList(),
    val capabilities: Set<SportsCapability> = emptySet(),
    val author: String = "",
    val homepage: String? = null
)

@Serializable
data class SportsRepositoryManifest(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val description: String = "",
    val plugins: List<SportsPluginManifest> = emptyList()
)

@Serializable
data class SportsProviderState(
    val pluginId: String,
    val repositoryUrl: String,
    val installedVersion: String,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val lastCheckedAtEpochMs: Long? = null,
    val lastError: String? = null
)

@Serializable
data class SportsTeam(
    val id: String,
    val name: String,
    val shortName: String? = null,
    val logoUrl: String? = null
)

@Serializable
data class SportsEvent(
    val id: String,
    val sport: String,
    val league: String? = null,
    val homeTeam: SportsTeam? = null,
    val awayTeam: SportsTeam? = null,
    val startsAtUtc: String,
    val status: String = "scheduled",
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val providerId: String,
    val authorizedStreamUrl: String? = null
)
