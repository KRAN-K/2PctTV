package com.euthopiar.core.streams

/**
 * Shared language policy for stream results from every provider (addons, scrapers and playlists).
 *
 * Known non-English-only releases are excluded. English and MULTI releases are retained.
 * Missing/ambiguous metadata is retained because metadata absence is not evidence that
 * the audio is non-English; the player must inspect/select an English audio track at playback.
 */
object EnglishStreamPolicy {
    private val englishCodes = setOf("ENG", "EN", "ENGLISH")
    private val multiCodes = setOf("MULTI", "DUAL")

    fun isEnglishCompatible(stream: StreamItem): Boolean {
        val languages = (stream.audioLanguages + AudioLanguageDiscovery.parseAudioLanguagesFromMetadata(
            (listOfNotNull(stream.name, stream.title, stream.description, stream.filename) + stream.audioLanguages).joinToString(" ")
        )).map { normalize(it) }.filter { it.isNotBlank() }.toSet()

        if (languages.isEmpty()) return true
        if (languages.any { it in englishCodes || it in multiCodes }) return true
        return false
    }

    fun filter(streams: List<StreamItem>, enabled: Boolean): List<StreamItem> =
        if (!enabled) streams else streams.filter(::isEnglishCompatible)

    private fun normalize(value: String): String = when (value.trim().lowercase()) {
        "en", "eng", "english" -> "ENG"
        "multi", "dual" -> "MULTI"
        "und", "unknown", "un", "undefined" -> ""
        else -> value.trim().uppercase()
    }
}
