package com.nuvio.tv.domain.model

import androidx.compose.runtime.Immutable
import java.text.Normalizer

/** A title someone chose not to see. [ids] are all the ids add-ons are known to give it. */
@Immutable
data class HiddenTitle(
    val id: String,
    val series: Boolean,
    val name: String,
    val ids: Set<String> = setOf(id)
)

/** The titles one profile has hidden, newest first. */
@Immutable
data class HiddenTitles(val titles: List<HiddenTitle> = emptyList()) {
    // TMDB numbers movies and shows separately, so an id alone can mean two titles.
    private val keys: Set<String> = titles.flatMapTo(HashSet()) { title -> title.ids.map { key(title.series, it) } }

    val isEmpty: Boolean get() = titles.isEmpty()

    fun hides(id: String, type: String): Boolean = keys.isNotEmpty() && key(isSeriesLikeType(type), id) in keys

    fun hides(item: MetaPreview): Boolean =
        hides(item.id, item.apiType) || item.imdbId?.let { hides(it, item.apiType) } == true

    fun entryFor(item: MetaPreview): HiddenTitle? = titles.firstOrNull { title ->
        title.series == isSeriesLikeType(item.apiType) && (item.id in title.ids || item.imdbId in title.ids)
    }

    private companion object {
        fun key(series: Boolean, id: String) = if (series) "s|$id" else "m|$id"
    }
}

fun List<MetaPreview>.withoutHidden(hidden: HiddenTitles?): List<MetaPreview> {
    if (hidden == null || hidden.isEmpty || none(hidden::hides)) return this
    return filterNot(hidden::hides)
}

fun CatalogRow.withoutHidden(hidden: HiddenTitles?): CatalogRow {
    val kept = items.withoutHidden(hidden)
    return if (kept === items) this else copy(items = kept)
}

/** Search still finds a hidden title for someone who types its whole name. */
fun CatalogRow.withoutHiddenUnlessNamed(hidden: HiddenTitles?, query: String): CatalogRow {
    if (hidden == null || hidden.isEmpty) return this
    val asked = query.plainTitle()
    val kept = items.filter { !hidden.hides(it) || it.name.plainTitle() == asked }
    return if (kept.size == items.size) this else copy(items = kept)
}

private val ACCENTS = Regex("\\p{M}+")
private val NOT_LETTERS = Regex("[^\\p{L}\\p{N}]+")

internal fun String.plainTitle(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().replace(NOT_LETTERS, " ").trim()
