package com.euthopiar.ui.sports

/** Selection/failover model; playback URLs and provider DRM remain externally configured. */
data class SportsChannel(
    val id: String,
    val name: String,
    val kind: String,
    val url: String?,
    val drmScheme: String = "clearkey",
    val drmKid: String? = null,
    val drmKey: String? = null,
    val enabled: Boolean = true
) {
    /** ClearKey licence as one "kid:key" string for the player, or null when the scheme carries no key material. */
    val clearKeyLicense: String?
        get() = if (drmScheme == "clearkey" && !drmKid.isNullOrBlank() && !drmKey.isNullOrBlank()) {
            "$drmKid:$drmKey"
        } else null
}

data class SportsChannelCategory(val category: String, val defaultChannelId: String, val channels: List<SportsChannel>) {
    /** Default channel first, then remaining configured channels in source order. */
    fun orderedCandidates(): List<SportsChannel> {
        val enabled = channels.filter { it.enabled && !it.url.isNullOrBlank() }
        val preferred = enabled.firstOrNull { it.id == defaultChannelId }
        return if (preferred == null) enabled else listOf(preferred) + enabled.filterNot { it.id == preferred.id }
    }
    /** Entering Sports selects the configured default, or the first available fallback. */
    fun initialChannel(): SportsChannel? = orderedCandidates().firstOrNull()
    /** Return next untried channel after a playback failure. */
    fun nextAfterFailure(failedChannelId: String, attemptedIds: Set<String>): SportsChannel? =
        orderedCandidates().firstOrNull { it.id != failedChannelId && it.id !in attemptedIds }
}