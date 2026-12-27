package com.euthopiar.ui.sports

import com.euthopiar.core.addons.AddonCatalog
import com.euthopiar.core.addons.HomeCatalogDefinition
import com.euthopiar.core.addons.LIVE_ADDON_TYPES
import com.euthopiar.core.addons.ManagedAddon
import com.euthopiar.core.addons.enabledAddons
import com.euthopiar.core.addons.supportsPagination
import com.euthopiar.core.addons.supportsStream
import com.euthopiar.core.js.network.httpRequestRaw
import com.euthopiar.core.streams.StreamItem
import com.euthopiar.core.streams.StreamsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** An add-on's listing for a game. The player finds its streams again by [listingId], so links are never stale. */
data class SportsWatchOption(
    val listingId: String,
    val addonName: String,
    val title: String,
    /** Streams the player can open right now. Zero means the add-on lists the game but has no working stream. */
    val sourceCount: Int,
    val qualities: List<String> = emptyList(),
    val dateConfirmed: Boolean = true,
    /** Present for user-configured M3U entries that should bypass add-on listing lookup. */
    val directStreamUrl: String? = null,
    val directStreamHeaders: Map<String, String> = emptyMap()
)

sealed interface SportsWatchResult {
    /** No enabled add-on offers live channels or events. */
    data object NoProviders : SportsWatchResult

    data class Searched(
        val options: List<SportsWatchOption>,
        val searchedAddons: List<String>,
        val failedAddons: List<String>
    ) : SportsWatchResult
}

/**
 * Finds streams for a game in the add-ons the user has installed and enabled. Scores and schedules
 * come from elsewhere; nothing here reads them beyond the game being looked for.
 */
class SportsStreamResolver(
    private val fetch: suspend (String) -> String = ::fetchAddonJson,
    private val streamsFor: suspend (String) -> List<StreamItem> = { id ->
        StreamsRepository.fetchStreamsSnapshot(type = "live", videoId = id, timeoutMs = STREAM_TIMEOUT_MS)
    },
    private val timeoutMs: Long = CATALOG_TIMEOUT_MS
) {
    suspend fun find(event: TheSportsDbEvent, addons: List<ManagedAddon>): SportsWatchResult = coroutineScope {
        val providers = addons.enabledAddons().map { it to liveCatalogs(it, event) }.filter { it.second.isNotEmpty() }
        if (providers.isEmpty()) return@coroutineScope SportsWatchResult.NoProviders

        val searched = providers.map { (addon, catalogs) -> async { addon to searchAddon(event, addon, catalogs) } }.awaitAll()
        val matches = searched.flatMap { (addon, result) -> result.matches.map { addon to it } }
        // Prefer listings dated to this game over ones a day off, such as tomorrow's game in a series.
        val hasExact = matches.any { it.second.second == ListingDateMatch.SAME_GAME }
        val options = matches
            .filterNot { hasExact && it.second.second == ListingDateMatch.NEARBY_DAY }
            .sortedByDescending { it.second.second }
            .distinctBy { it.second.first.id }
            .take(MAX_LISTINGS)
            .map { (addon, match) ->
                async {
                    val streams = playable(event, match.first.id)
                    SportsWatchOption(
                        listingId = match.first.id,
                        addonName = addon.displayTitle,
                        title = match.first.title,
                        sourceCount = streams.size,
                        qualities = streams.mapNotNull { it.quality }.filter { it.any(Char::isDigit) }.distinct().take(3),
                        dateConfirmed = match.second != ListingDateMatch.UNKNOWN
                    )
                }
            }.awaitAll()
        SportsWatchResult.Searched(
            options = options.sortedByDescending { it.sourceCount > 0 },
            searchedAddons = providers.map { it.first.displayTitle },
            failedAddons = searched.filter { it.second.failed }.map { it.first.displayTitle }
        )
    }

    private class AddonSearch(val matches: List<Pair<SportsListing, ListingDateMatch>>, val failed: Boolean)

    private suspend fun searchAddon(
        event: TheSportsDbEvent, addon: ManagedAddon, catalogs: List<CatalogQuery>
    ): AddonSearch = coroutineScope {
        val permits = Semaphore(4)
        val results = catalogs.map { query -> async { permits.withPermit { attempt { searchCatalog(event, query) } } } }.awaitAll()
        AddonSearch(
            matches = results.flatMap { it.orEmpty() }
                // An ID the add-on cannot stream would only fail in the player.
                .filter { addon.manifest?.supportsStream("live", it.first.id) == true },
            failed = results.all { it == null }
        )
    }

    private suspend fun searchCatalog(event: TheSportsDbEvent, query: CatalogQuery): List<Pair<SportsListing, ListingDateMatch>> {
        var skip = 0
        repeat(if (query.pages) MAX_PAGES else 1) {
            val page = parseListings(fetch(query.definition.buildCatalogUrl(skip, query.genre, query.search)), query.definition.catalogName)
            val matches = page.listings.mapNotNull { listing ->
                SportsListingMatcher.match(event, listing)?.let { listing to it }
            }
            if (matches.isNotEmpty() || page.rawCount == 0) return matches
            skip += page.rawCount
        }
        return emptyList()
    }

    private suspend fun playable(event: TheSportsDbEvent, listingId: String): List<StreamItem> =
        attempt(STREAM_TIMEOUT_MS + 2_000L) { streamsFor(listingId) }.orEmpty().filter { stream ->
            (stream.isTorrentStream || stream.playableDirectUrl?.toHttpUrlOrNull() != null) &&
                !clearlyWrongSport(event, stream)
        }

    /**
     * Some live add-ons return a valid stream URL whose own metadata describes a different sport
     * than the matched catalog item. Keep generic feed labels, but never advertise an explicit
     * cross-sport stream as a source for this event.
     */
    private fun clearlyWrongSport(event: TheSportsDbEvent, stream: StreamItem): Boolean {
        val metadata = listOfNotNull(
            stream.name, stream.title, stream.description, stream.filename, stream.sourceName,
            stream.tags.joinToString(" ")
        ).joinToString(" ").lowercase()
        if (metadata.isBlank()) return false
        val target = event.sport.lowercase()
        val incompatible = when (target) {
            "american football", "football" -> NON_FOOTBALL_SPORTS
            "soccer" -> NON_SOCCER_SPORTS
            "basketball" -> NON_BASKETBALL_SPORTS
            "baseball" -> NON_BASEBALL_SPORTS
            "ice hockey", "hockey" -> NON_HOCKEY_SPORTS
            else -> emptySet()
        }
        return incompatible.any { marker -> Regex("""\\b${Regex.escape(marker)}\\b""").containsMatchIn(metadata) }
    }

    /** Null when the add-on failed or took too long, so one bad add-on cannot hide the others. */
    private suspend fun <T : Any> attempt(limitMs: Long = timeoutMs, block: suspend () -> T): T? = try {
        withTimeout(limitMs) { block() }
    } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
        null
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val CATALOG_TIMEOUT_MS = 12_000L
        private const val STREAM_TIMEOUT_MS = 15_000L
        private const val MAX_LISTINGS = 8
        private const val MAX_PAGES = 3
        private const val MAX_CATALOGS = 12
        private val NON_FOOTBALL_SPORTS = setOf(
            "darts", "snooker", "billiards", "pool", "tennis", "golf", "cricket", "rugby",
            "boxing", "mma", "ufc", "wrestling", "volleyball", "badminton", "motorsport",
            "formula 1", "f1", "nascar", "table tennis", "ping pong", "poker", "esports"
        )
        private val NON_SOCCER_SPORTS = NON_FOOTBALL_SPORTS + setOf("american football", "nfl", "basketball", "nba", "baseball", "mlb", "hockey", "nhl")
        private val NON_BASKETBALL_SPORTS = NON_FOOTBALL_SPORTS + setOf("american football", "nfl", "soccer", "mls", "baseball", "mlb", "hockey", "nhl")
        private val NON_BASEBALL_SPORTS = NON_FOOTBALL_SPORTS + setOf("american football", "nfl", "soccer", "mls", "basketball", "nba", "hockey", "nhl")
        private val NON_HOCKEY_SPORTS = NON_FOOTBALL_SPORTS + setOf("american football", "nfl", "soccer", "mls", "basketball", "nba", "baseball", "mlb")
    }

    internal class CatalogQuery(
        val definition: HomeCatalogDefinition, val search: String? = null, val genre: String? = null, val pages: Boolean = false
    )

    private fun liveCatalogs(addon: ManagedAddon, event: TheSportsDbEvent): List<CatalogQuery> {
        val manifest = addon.manifest ?: return emptyList()
        return manifest.catalogs.filter { it.type.lowercase() in LIVE_ADDON_TYPES }
            // Catalogs for this sport first, in case an add-on has very many.
            .sortedByDescending { sportScore(event, "${it.name} ${it.id}") }
            .flatMap { catalog -> queriesFor(addon, catalog, event) }
            .take(MAX_CATALOGS)
    }

    private fun queriesFor(addon: ManagedAddon, catalog: AddonCatalog, event: TheSportsDbEvent): List<CatalogQuery> {
        // Another sport's catalog cannot hold this game.
        if (sportScore(event, "${catalog.name} ${catalog.id}") < 0) return emptyList()
        val definition = HomeCatalogDefinition(
            key = "${addon.manifest?.id}:${catalog.type}:${catalog.id}",
            defaultTitle = catalog.name,
            catalogName = catalog.name,
            addonName = addon.displayTitle,
            manifestUrl = addon.manifestUrl,
            type = catalog.type,
            catalogId = catalog.id,
            supportsPagination = catalog.supportsPagination()
        )
        val required = catalog.extra.filter { it.isRequired }.map { it.name.lowercase() }
        val genres = catalog.extra.firstOrNull { it.name.equals("genre", ignoreCase = true) }?.options.orEmpty()
        val genre = genres.firstOrNull { sportScore(event, it) > 0 }
        val canSearch = catalog.extra.any { it.name.equals("search", ignoreCase = true) }
        return buildList {
            when {
                required.isEmpty() -> add(CatalogQuery(definition, genre = genre, pages = definition.supportsPagination))
                required == listOf("genre") && genre != null ->
                    add(CatalogQuery(definition, genre = genre, pages = definition.supportsPagination))
            }
            if (canSearch && required.all { it == "search" }) {
                add(CatalogQuery(definition, search = event.homeBadge?.shortName ?: event.homeTeam))
                add(CatalogQuery(definition, search = event.awayBadge?.shortName ?: event.awayTeam))
            }
        }
    }

    /** 1 when [text] names the game's sport, -1 when it only names others, 0 when it names none. */
    private fun sportScore(event: TheSportsDbEvent, text: String): Int {
        val sports = SportsListingMatcher.competitionsIn(text).map { it.sport }
        return when {
            sports.isEmpty() -> 0
            event.sport in sports -> 1
            else -> -1
        }
    }
}

internal class ListingPage(val listings: List<SportsListing>, val rawCount: Int)

/** Reads a Stremio catalog response. Movies and series are skipped: a game is a live item. */
internal fun parseListings(payload: String, catalogName: String): ListingPage {
    val metas = JSONObject(payload).optJSONArray("metas") ?: return ListingPage(emptyList(), 0)
    val listings = (0 until metas.length()).mapNotNull { index ->
        val meta = metas.optJSONObject(index) ?: return@mapNotNull null
        fun text(key: String) = if (meta.isNull(key)) "" else meta.optString(key).trim()
        val type = text("type").lowercase()
        if (text("id").isEmpty() || text("name").isEmpty() || (type.isNotEmpty() && type !in LIVE_ADDON_TYPES)) {
            return@mapNotNull null
        }
        val genres = (meta.optJSONArray("genres") ?: meta.optJSONArray("genre"))
            ?.let { list -> (0 until list.length()).joinToString(" ") { list.optString(it) } }.orEmpty()
        SportsListing(
            id = text("id"),
            title = text("name"),
            description = listOf(text("releaseInfo"), text("description")).filter { it.isNotEmpty() }.joinToString("\n"),
            category = "$catalogName | $genres",
            released = text("released").ifEmpty { null }
        )
    }
    return ListingPage(listings, metas.length())
}

private suspend fun fetchAddonJson(url: String): String {
    val response = httpRequestRaw("GET", url, emptyMap(), "", followRedirects = true)
    check(response.status in 200..299) { "HTTP ${response.status}" }
    return response.body
}
