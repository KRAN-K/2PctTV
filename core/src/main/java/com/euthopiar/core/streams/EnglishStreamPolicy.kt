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
    // ISO 639-1/2/3 codes and common names. Unrecognized labels are deliberately retained.
    private val knownNonEnglishCodes = setOf(
        "AF", "AFR", "AFRIKAANS", "SQ", "ALB", "SQI", "ALBANIAN",
        "AR", "ARA", "ARABIC", "HY", "HYE", "ARMENIAN",
        "BN", "BEN", "BENGALI", "BG", "BUL", "BULGARIAN",
        "ZH", "CHI", "ZHO", "CHINESE", "HR", "SCR", "HRV", "CROATIAN",
        "CS", "CZE", "CES", "CZECH", "DA", "DAN", "DANISH",
        "NL", "DUT", "NLD", "DUTCH", "ET", "EST", "ESTONIAN",
        "FI", "FIN", "FINNISH", "FR", "FRE", "FRA", "FRENCH",
        "DE", "GER", "DEU", "GERMAN", "EL", "GRE", "ELL", "GREEK",
        "HE", "HEB", "HEBREW", "HI", "HIN", "HINDI", "HU", "HUN", "HUNGARIAN",
        "IS", "ICE", "ISL", "ICELANDIC", "ID", "IND", "INDONESIAN",
        "IT", "ITA", "ITALIAN", "JA", "JPN", "JAPANESE", "KO", "KOR", "KOREAN",
        "LV", "LAV", "LATVIAN", "LT", "LIT", "LITHUANIAN",
        "MS", "MAY", "MSA", "MALAY", "NO", "NOR", "NORWEGIAN",
        "FA", "PER", "FAS", "PERSIAN", "PL", "POL", "POLISH",
        "PT", "POR", "PORTUGUESE", "RO", "RUM", "RON", "ROMANIAN",
        "RU", "RUS", "RUSSIAN", "SR", "SRP", "SERBIAN",
        "SK", "SLO", "SLK", "SLOVAK", "SL", "SLV", "SLOVENIAN",
        "ES", "SPA", "SPANISH", "SV", "SWE", "SWEDISH",
        "TH", "THA", "THAI", "TR", "TUR", "TURKISH",
        "UK", "UKR", "UKRAINIAN", "UR", "URD", "URDU",
        "VI", "VIE", "VIETNAMESE", "YI", "YID", "YIDDISH"
    )

    fun isEnglishCompatible(stream: StreamItem): Boolean {
        val languages = (stream.audioLanguages + AudioLanguageDiscovery.parseAudioLanguagesFromMetadata(
            (listOfNotNull(stream.name, stream.title, stream.description, stream.filename) + stream.audioLanguages).joinToString(" ")
        )).map { normalize(it) }.filter { it.isNotBlank() }.toSet()

        // Unknown or missing language tags must not cause false negatives.
        return languages.isEmpty() || languages.any {
            it in englishCodes || it in multiCodes || it !in knownNonEnglishCodes
        }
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
