package com.euthopiar.core.util

import com.euthopiar.core.model.ContentRegionPreset
import kotlinx.serialization.Serializable

/** A Home row somebody made in the app. [path] is the title server's address for it, without the host. */
@Serializable
data class CustomCategory(val title: String, val path: String)

/** Which Home rows somebody turned off, by title, the ones they added and the order they chose. */
@Serializable
data class HomeCategoryChoices(
    val hidden: Set<String> = emptySet(),
    val custom: List<CustomCategory> = emptyList(),
    /** Every row's title in the order somebody put them in. Empty means the usual order. */
    val order: List<String> = emptyList()
) {
    private val ranks: Map<String, Int> by lazy { order.withIndex().associate { it.value to it.index } }

    /** Where [title] goes in [order]. Rows that came later, such as a new add-on's, go last. */
    fun rank(title: String): Int = ranks[title] ?: Int.MAX_VALUE

    val visibleCustom: List<CustomCategory> get() = custom.filter { it.title !in hidden }
}

enum class CategoryGenre(val label: String, val movieId: String?, val tvId: String?) {
    ACTION("Action", "28", "10759"),
    ADVENTURE("Adventure", "12", "10759"),
    ANIMATION("Animation", "16", "16"),
    COMEDY("Comedy", "35", "35"),
    CRIME("Crime", "80", "80"),
    DOCUMENTARY("Documentary", "99", "99"),
    DRAMA("Drama", "18", "18"),
    FAMILY("Family", "10751", "10751"),
    FANTASY("Fantasy", "14", "10765"),
    HISTORY("History", "36", null),
    HORROR("Horror", "27", null),
    KIDS("Kids", null, "10762"),
    MUSIC("Music", "10402", null),
    MYSTERY("Mystery", "9648", "9648"),
    REALITY("Reality", null, "10764"),
    ROMANCE("Romance", "10749", null),
    SCIFI("Sci-Fi", "878", "10765"),
    THRILLER("Thriller", "53", null),
    WAR("War", "10752", "10768"),
    WESTERN("Western", "37", "37");

    fun id(tv: Boolean): String? = if (tv) tvId else movieId
}

enum class CategoryService(val label: String, val provider: String, val network: Int) {
    NETFLIX("Netflix", "8", 213),
    HBO("HBO", "1899", 49),
    CINEMAX("Cinemax", "289", 359),
    DISNEY("Disney+", "337", 2739),
    PRIME("Prime Video", "9", 1024),
    HULU("Hulu", "15", 453),
    APPLE("Apple TV+", "350", 2552),
    PARAMOUNT("Paramount+", "2303|2616", 4330),
    PEACOCK("Peacock", "386", 3353),
    STARZ("Starz", "43", 318),
    AMC("AMC", "526", 174)
}

/** What somebody picked while adding a category. */
data class CategoryRequest(
    val tv: Boolean = false,
    val genre: CategoryGenre? = null,
    val service: CategoryService? = null,
    /** First year of the decade, such as 1980. */
    val decade: Int? = null,
    /** A subject such as "christmas" or, for movies, an actor. */
    val topic: String = "",
    val name: String = ""
) {
    val isEmpty: Boolean get() = genre == null && service == null && decade == null && topic.isBlank()

    /** The name typed in, or one made from the choices, such as "1980s Comedy Movies on Netflix". */
    fun title(): String = name.trim().ifBlank {
        listOfNotNull(
            decade?.let { "${it}s" },
            topic.trim().replaceFirstChar(Char::uppercase).ifBlank { null },
            genre?.label,
            if (tv) "Shows" else "Movies",
            service?.let { "on ${it.label}" }
        ).joinToString(" ")
    }

    /** [topicFilter] is what the title server calls [topic], such as "with_keywords=207317". */
    internal fun path(topicFilter: String?): String {
        val date = if (tv) "first_air_date" else "primary_release_date"
        val filters = buildList {
            genre?.id(tv)?.let { add("with_genres=$it") }
            service?.let {
                if (tv) add("with_networks=${it.network}")
                else add("with_watch_providers=${it.provider}&watch_region=US&with_watch_monetization_types=flatrate")
            }
            decade?.let { add("$date.gte=$it-01-01&$date.lte=${it + 9}-12-31") }
            topicFilter?.let { add(it) }
            // Cinemax's late-night adult series are not marked as adult, but few people rate them.
            add("vote_count.gte=${if (tv && service == CategoryService.CINEMAX) 100 else 20}")
            add("without_keywords=155477&include_adult=false&sort_by=popularity.desc")
        }
        return "/discover/${if (tv) "tv" else "movie"}?${filters.joinToString("&")}"
    }
}

/**
 * All of [titles], which are in their usual order, in the order somebody chose.
 * Titles that aren't in that order yet go last.
 */
fun HomeCategoryChoices.arrange(titles: List<String>): List<String> = titles.distinct().sortedBy(::rank)

/** Moves [title] by [steps] among the rows that are turned on. Hidden rows keep their places. */
fun moveHomeRow(all: List<String>, hidden: Set<String>, title: String, steps: Int): List<String> {
    val shown = all.filter { it !in hidden }
    val from = shown.indexOf(title)
    if (from < 0) return all
    val moved = shown.toMutableList().apply { add((from + steps).coerceIn(shown.indices), removeAt(from)) }.iterator()
    return all.map { if (it in hidden) it else moved.next() }
}

/** Titles of the rows Home can show by itself for [preset], without repeats. */
fun builtInHomeCategories(preset: ContentRegionPreset): List<String> {
    val core = TmdbBridge.buildRegionalCoreFeeds(preset, "", "").map { it.title }
    return (core + TmdbBridge.rails(preset).map { it.first }).distinct()
}
