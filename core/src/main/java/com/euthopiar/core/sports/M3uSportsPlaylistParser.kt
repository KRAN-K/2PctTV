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
    val logoUrl: String? = null
)

object M3uSportsPlaylistParser {
    private const val EXTINF = "#EXTINF:"

    /**
     * Returns valid channels in playlist order. Malformed entries are skipped
     * without preventing later entries from being parsed.
     */
    fun parse(contents: String): List<M3uSportsChannel> {
        val result = mutableListOf<M3uSportsChannel>()
        var pending: PendingEntry? = null

        contents.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() || line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                line.startsWith(EXTINF, ignoreCase = true) -> {
                    pending = parseExtInf(line)
                }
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
                            logoUrl = entry?.logoUrl?.takeIf(::isHttpUrl)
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
        val logoUrl: String?
    )

    private fun parseExtInf(line: String): PendingEntry {
        val metadata = line.substringAfter(EXTINF, "")
        val title = metadata.substringAfterLast(',', "").trim()
        return PendingEntry(
            name = title,
            group = attribute(metadata, "group-title"),
            tvgId = attribute(metadata, "tvg-id"),
            logoUrl = attribute(metadata, "tvg-logo")
        )
    }

    private fun attribute(source: String, key: String): String? {
        val escaped = Regex.escape(key)
        val pattern = Regex("""(?:^|\\s)$escaped\\s*=\\s*(?:"([^"]*)"|'([^']*)'|([^\\s,]+))""", RegexOption.IGNORE_CASE)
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
