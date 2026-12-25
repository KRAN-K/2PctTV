package com.euthopiar.ui.sports

/** Shared provider-neutral status and team-name normalization for sports screens and tests. */
internal fun normalizedSportsStatus(status: String?): String =
    status.orEmpty().trim().lowercase().replace(Regex("\\s+"), " ")

internal fun normalizedSportsTeamName(name: String?): String =
    name.orEmpty().lowercase()
        .replace(Regex("['’]"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

/**
 * Match provider and directory team labels that refer to the same NFL franchise.
 * ESPN commonly returns full city names while directory searches/favorites may
 * use familiar short forms such as "LA Rams" or "SF 49ers".
 */
internal fun sportsTeamsMatch(first: String?, second: String?): Boolean {
    val left = canonicalSportsTeamName(first)
    return left.isNotBlank() && left == canonicalSportsTeamName(second)
}

/** Normalizes a team name and expands familiar NFL short forms ("SF 49ers"). */
internal fun canonicalSportsTeamName(name: String?): String {
    val aliases = mapOf(
        "la rams" to "los angeles rams",
        "la chargers" to "los angeles chargers",
        "ny giants" to "new york giants",
        "ny jets" to "new york jets",
        "sf 49ers" to "san francisco 49ers",
        "san fran 49ers" to "san francisco 49ers",
        "ne patriots" to "new england patriots",
        "gb packers" to "green bay packers",
        "kc chiefs" to "kansas city chiefs",
        "no saints" to "new orleans saints",
        "tb buccaneers" to "tampa bay buccaneers",
        "lv raiders" to "las vegas raiders",
        "az cardinals" to "arizona cardinals"
    )
    val normalized = normalizedSportsTeamName(name)
    return aliases[normalized] ?: normalized
}

internal fun isCompletedSportsStatus(status: String?): Boolean {
    val value = normalizedSportsStatus(status)
    return value in setOf("ft", "aet", "pen", "final", "finished", "full time", "ended", "complete", "completed") ||
        value.startsWith("ft-") || value.startsWith("final/") || value.startsWith("final ") || value.contains("finished") || value.contains("full time")
}

internal fun isUpcomingSportsStatus(status: String?): Boolean {
    val value = normalizedSportsStatus(status)
    return value in setOf("", "ns", "not started", "scheduled", "upcoming", "pre-game", "pregame") ||
        value.startsWith("scheduled") || value.startsWith("not started")
}

/** Recognizes live-game labels across providers without treating negative phrases as active. */
internal fun isGameStatusActive(status: String?): Boolean {
    val value = normalizedSportsStatus(status)
    if (value.isBlank()) return false
    if (value in setOf(
            "ft", "aet", "pen", "final", "finished", "full time", "ended",
            "complete", "completed", "not started", "scheduled", "postponed",
            "cancelled", "canceled", "abandoned", "suspended", "ns",
            "not live", "not in progress"
        ) || value.startsWith("not live ") || value.startsWith("not in progress ")
    ) return false

    return value in setOf(
        "live", "in play", "playing", "in progress", "ht", "half time",
        "halftime", "break", "ot", "overtime"
    ) ||
        value.matches(Regex("^(1h|2h|q[1-4]|p[1-3]|[1-9]th inning|top [1-9]|bottom [1-9])$")) ||
        value.matches(Regex("^(1st|2nd) half$")) ||
        value.matches(Regex("^(1st|2nd|3rd|4th) quarter$")) ||
        value.matches(Regex("^(1st|2nd|3rd) period$")) ||
        Regex("\\b(live|in progress|playing)\\b").containsMatchIn(value) ||
        Regex("\\b(qtr|quarter|period|inning)\\b").containsMatchIn(value)
}

/** Only alert on a transition after an event has an established stored snapshot. */
internal fun shouldNotifyGameStarted(previousSnapshot: String?, currentStatus: String?): Boolean {
    if (previousSnapshot == null) return false
    val previousStatus = previousSnapshot.substringAfter('|', "")
    return isGameStatusActive(currentStatus) &&
        !isGameStatusActive(previousStatus) && !isCompletedSportsStatus(previousStatus)
}
