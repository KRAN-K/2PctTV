package com.euthopiar.core.util

import com.euthopiar.core.addons.HomeCatalogParser
import com.euthopiar.core.model.CatalogRow
import com.euthopiar.core.network.DohDns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Home rows from Stremio's public movie database, for when the usual server has nothing. */
object CinemetaCatalog {
    private val rows = listOf(
        "Popular Movies" to "movie/top",
        "Popular TV Shows" to "series/top",
        "Featured Movies" to "movie/imdbRating",
        "Featured TV Shows" to "series/imdbRating",
        "Action Movies" to "movie/top/genre=Action",
        "Comedy Movies" to "movie/top/genre=Comedy",
        "Drama TV Shows" to "series/top/genre=Drama",
        "Family Movies" to "movie/top/genre=Family"
    )

    suspend fun homeRows(
        client: OkHttpClient = DohDns.metadataClient,
        base: String = "https://v3-cinemeta.strem.io"
    ): List<CatalogRow> = coroutineScope {
        rows.map { (title, path) ->
            async {
                val items = withTimeoutOrNull(8_000) { fetch(client, "$base/catalog/$path.json") }.orEmpty()
                if (items.isEmpty()) null else CatalogRow(title = title, items = items)
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun fetch(client: OkHttpClient, url: String) = try {
        runInterruptible(Dispatchers.IO) {
            client.newCall(Request.Builder().url(url).header("User-Agent", TmdbBridge.DEFAULT_USER_AGENT).build()).execute().use {
                if (it.isSuccessful) it.body?.string().orEmpty() else ""
            }
        }.let { HomeCatalogParser.parseCatalog(payload = it, addonName = "Cinemeta", maxItems = 20) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }
}
