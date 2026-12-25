package com.euthopiar.core.sports

/**
 * Conservative bridge between a game's official broadcast labels and user-supplied M3U channels.
 *
 * This deliberately uses exact normalized names and a small explicit alias list. It does not
 * guess from team names, fuzzy-match unrelated channels, or resolve stream URLs.
 */
object M3uSportsBroadcastMatcher {
    private val qualitySuffix = Regex("""\\s+(?:sd|hd|fhd|uhd|4k|8k|\\d{3,4}p)$""", RegexOption.IGNORE_CASE)
    private val punctuation = Regex("""[^a-z0-9]+""")

    fun match(
        broadcastNames: List<String>,
        channels: List<M3uSportsChannel>
    ): List<M3uSportsChannel> {
        val requested = broadcastNames
            .flatMap(::keysFor)
            .toSet()
        if (requested.isEmpty()) return emptyList()
        return channels.filter { channel ->
            keysFor(channel.name).any { it in requested } ||
                channel.group?.let(::keysFor)?.any { it in requested } == true
        }.distinctBy { it.streamUrl }
    }

    private fun keysFor(raw: String): Set<String> {
        val base = normalize(raw)
        if (base.isBlank()) return emptySet()
        val aliases = when (base) {
            "fox sports 1" -> setOf("fs1")
            "fox sports 2" -> setOf("fs2")
            "fs1" -> setOf("fox sports 1")
            "fs2" -> setOf("fox sports 2")
            "espn 2" -> setOf("espn2")
            "espn2" -> setOf("espn 2")
            "espn news" -> setOf("espnnews")
            "espnnews" -> setOf("espn news")
            "cbs sports network" -> setOf("cbssn")
            "cbssn" -> setOf("cbs sports network")
            else -> emptySet()
        }
        return setOf(base) + aliases
    }

    private fun normalize(raw: String): String {
        val withoutQuality = raw.trim().replace(qualitySuffix, "")
        return punctuation.replace(withoutQuality.lowercase(), " ").trim().replace(Regex("""\\s+"""), " ")
    }
}
