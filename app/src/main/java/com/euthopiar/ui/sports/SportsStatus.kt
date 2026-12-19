package com.euthopiar.ui.sports

/** Shared provider-neutral status and team-name normalization for sports screens and tests. */
internal fun normalizedSportsStatus(status: String?): String =
    status.orEmpty().trim().lowercase().replace(Regex("\\s+"), " ")

internal fun normalizedSportsTeamName(name: String?): String =
    name.orEmpty().lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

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
