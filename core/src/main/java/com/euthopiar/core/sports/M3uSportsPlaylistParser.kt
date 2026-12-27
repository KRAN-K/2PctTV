package com.euthopiar.core.sports

import java.net.URI

/**
 * Parses standard, user-supplied M3U/M3U8 channel playlists.
 *
 * This parser only reads playlist metadata and validates HTTP(S) stream URLs.
 * It does not fetch playlists, resolve protected links, or add provider-specific
 * access-control workarounds. The caller remains responsible for source rights.
 */
data class M3uSportsChannel(
    val name: String,
    val streamUrl: String,
    val group: String? = null,
    val tvgId: String? = null,
    /** Explicit language label supplied by the playlist (for example tvg-language="English"). */
    val audioLanguage: String? = null,
    val logoUrl: String? = null,
    val headers: Map<String, String> = emptyMap()
)

object M3uSportsPlaylistParser {
    private const val EXTINF = "#EXTINF:"
    private val nonEnglishLanguageCodes = setOf("AR", "ARA", "ARABIC", "ES", "SPA", "SPANISH", "FR", "FRA", "FRENCH", "DE", "DEU", "GERMAN", "IT", "ITA", "ITALIAN", "PT", "POR", "PORTUGUESE", "RU", "RUS", "RUSSIAN", "ZH", "CHI", "CHINESE", "JA", "JPN", "JAPANESE", "KO", "KOR", "KOREAN", "HI", "HIN", "HINDI")

    /** Keep unknown and multi-audio channels; only remove channels explicitly labelled non-English. */
    fun filterEnglishOnly(channels: List<M3uSportsChannel>, enabled: Boolean): List<M3uSportsChannel> =
        if (!enabled) channels else channels.filter { channel ->
            val language = channel.audioLanguage?.trim()?.uppercase().orEmpty()
            language.isBlank() || language in setOf("EN", "ENG", "ENGLISH", "MULTI", "DUAL") || language !in nonEnglishLanguageCodes
        }

    /** Returns valid channels in playlist order; malformed entries are skipped. */
    fun parse(contents: String): List<M3uSportsChannel> {
        val result = mutableListOf<M3uSportsChannel>()
        var pending: PendingEntry? = null

        contents.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() || line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                line.startsWith(EXTINF, ignoreCase = true) -> pending = parseExtInf(line)
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) && pending != null ->
                    pending = pending?.withVlcOption(line.substringAfter(':'))
                line.startsWith("#") -> Unit
                pending != null -> {
                    val entry = pending
                    pending = null
                    if (isHttpUrl(line)) {
                        val name = entry?.name?.takeIf(String::isNotBlank)
                            ?: runCatching { URI(line).host }.getOrNull()
                            ?: line
                        result += M3uSportsChannel(
                            name = name,
                            streamUrl = line,
                            group = entry?.group,
                            tvgId = entry?.tvgId,
                            audioLanguage = entry?.audioLanguage,
                            logoUrl = entry?.logoUrl?.takeIf(::isHttpUrl),
                            headers = entry?.headers.orEmpty()
                        )
                    }
                }
            }
        }
        return result
    }

    private data class PendingEntry(
        val name: String,
        val group: String?,
        val tvgId: String?,
        val audioLanguage: String?,
        val logoUrl: String?,
        val headers: Map<String, String> = emptyMap()
    ) {
        fun withVlcOption(option: String): PendingEntry {
            val key = option.substringBefore('=').trim().lowercase()
            val value = option.substringAfter('=', "").trim().removeSurrounding("\"").removeSurrounding("'")
            val header = when (key) {
                "http-user-agent" -> "User-Agent"
                "http-referrer" -> "Referer"
                "http-origin" -> "Origin"
                else -> return this
            }
            if (value.isBlank() || value.length > 512 || value.any { it == '\r' || it == '\n' }) return this
            return copy(headers = headers + (header to value))
        }
    }

    private fun parseExtInf(line: String): PendingEntry {
        val metadata = line.substring(EXTINF.length)
        val title = metadata.substringAfterLast(',', "").trim()
        return PendingEntry(
            name = title,
            group = attribute(metadata, "group-title"),
            tvgId = attribute(metadata, "tvg-id"),
            audioLanguage = attribute(metadata, "tvg-language") ?: attribute(metadata, "language"),
            logoUrl = attribute(metadata, "tvg-logo")
        )
    }

    private fun attribute(source: String, key: String): String? {
        val escaped = Regex.escape(key)
        val pattern = Regex("""(?:^|\s)$escaped\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""", RegexOption.IGNORE_CASE)
        val match = pattern.find(source) ?: return null
        return (match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
    }

    private fun isHttpUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) &&
            !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}
