package com.nuvio.tv.ui.screens.search

import androidx.compose.runtime.Immutable
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape

/** A title on the search page and the add-on that opens it. */
@Immutable
data class SearchPoster(val item: MetaPreview, val addonBaseUrl: String) {
    val key: String get() = "${item.apiType}:${item.id}"
}

private val WORD_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")

/** Match rank for [title], lower being better, or null when it does not match [queryLower]. */
internal fun titleMatchRank(title: String, queryLower: String): Int? {
    val titleLower = title.lowercase()
    if (titleLower == queryLower) return 0
    if (titleLower.startsWith(queryLower)) return 1
    if (titleLower.contains(queryLower)) return 2

    // Allow multi-word matches such as "wolf wall" -> "The Wolf of Wall Street".
    // Each query word must consume a different title word.
    val queryWords = queryLower.split(WORD_SEPARATOR).filter { it.isNotEmpty() }
    if (queryWords.size < 2) return null
    val unmatchedTitleWords = titleLower.split(WORD_SEPARATOR).filterTo(mutableListOf()) { it.isNotEmpty() }
    val everyWordMatches = queryWords.all { word ->
        val index = unmatchedTitleWords.indexOfFirst { it.startsWith(word) }
        if (index >= 0) unmatchedTitleWords.removeAt(index)
        index >= 0
    }
    return if (everyWordMatches) 3 else null
}

/** Every row's first title, then every row's second, and so on, each title once. */
internal fun mixedPosters(rows: List<CatalogRow>): List<SearchPoster> {
    val placeOf = HashMap<String, Int>()
    val mixed = ArrayList<SearchPoster>()
    for (position in 0 until (rows.maxOfOrNull { it.items.size } ?: 0)) {
        for (row in rows) {
            val item = row.items.getOrNull(position) ?: continue
            if (item.id.startsWith("__placeholder_") || item.id.isBlank()) continue
            val names = item.identities()
            val known = names.firstNotNullOfOrNull(placeOf::get)
            if (known == null) {
                names.forEach { placeOf[it] = mixed.size }
                mixed += SearchPoster(if (item.posterShape == PosterShape.POSTER) item else item.copy(posterShape = PosterShape.POSTER), row.addonBaseUrl)
            } else {
                names.forEach { placeOf.putIfAbsent(it, known) }
                // Another list may know the score this one leaves out.
                val kept = mixed[known]
                if (kept.item.imdbRating == null && item.imdbRating != null) mixed[known] = kept.copy(item = kept.item.copy(imdbRating = item.imdbRating))
            }
        }
    }
    return mixed
}

/** What was found for [query] in one list: the best match first, and among equals the order the add-ons gave. */
internal fun foundPosters(rows: List<CatalogRow>, query: String): List<SearchPoster> {
    val wanted = query.trim().lowercase()
    return mixedPosters(rows).sortedBy { titleMatchRank(it.item.name, wanted) ?: Int.MAX_VALUE }
}

/** [next] in the order [shown] has: titles already on the screen stay where they are, new ones follow. */
internal fun inShownOrder(shown: List<SearchPoster>, next: List<SearchPoster>): List<SearchPoster> {
    val left = next.associateByTo(LinkedHashMap()) { it.key }
    val stayed = shown.mapNotNull { left.remove(it.key) }
    return stayed + left.values
}

/** A title's id, and its name and year: two add-ons may know the same film by different ids. */
private fun MetaPreview.identities(): List<String> {
    val kind = if (apiType == "tv") "series" else apiType
    val year = releaseInfo?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
    return listOfNotNull("$kind:$id", year?.let { "$kind:${name.trim().lowercase()}:$it" })
}
