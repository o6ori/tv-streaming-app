package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.util.asStable
import com.nuvio.tv.ui.util.formatHeroRuntime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest

/** The displayed hero owns one row/item identity independently of moving poster focus. */
internal data class ModernHeroSelection(val rowKey: String, val itemKey: String)

internal fun HeroCarouselRow.heroSelectionAt(index: Int): ModernHeroSelection? =
    items.getOrNull(index)?.let { ModernHeroSelection(key, it.key) }

internal fun resolveModernHeroItem(
    rows: Map<String, HeroCarouselRow>,
    selection: ModernHeroSelection?
): ModernCarouselItem? = selection?.let { selected ->
    rows[selected.rowKey]?.items?.firstOrNull { it.key == selected.itemKey }
}

internal data class ModernHeroFocus(val selection: ModernHeroSelection?, val delayMs: Long)

/** A newer focus cancels both the delay and any wait for the row to finish scrolling. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<ModernHeroFocus>.settledModernHeroSelections(
    verticalScrolling: Flow<Boolean>
): Flow<ModernHeroSelection> = transformLatest { focus ->
    val selection = focus.selection ?: return@transformLatest
    delay(focus.delayMs)
    verticalScrolling.first { !it }
    emit(selection)
}.buffer(0)

/** The cards focus would land on one row up and one row down, so their art is on disk before the move. */
internal fun adjacentRowPreviews(
    rows: List<HeroCarouselRow>,
    rowKey: String,
    focusedIndexByRow: Map<String, Int>
): List<MetaPreview> = adjacentRowItems(rows, rowKey, focusedIndexByRow).mapNotNull { it.metaPreview }

/** The cards focus would land on in the row above and the row below. */
internal fun adjacentRowItems(
    rows: List<HeroCarouselRow>,
    rowKey: String,
    focusedIndexByRow: Map<String, Int>
): List<ModernCarouselItem> {
    val index = rows.indexOfFirst { it.key == rowKey }
    if (index < 0) return emptyList()
    return listOf(index - 1, index + 1).mapNotNull { rowItemToLandOn(rows.getOrNull(it), focusedIndexByRow) }
}

/** The card focus would land on in [row]. */
internal fun rowItemToLandOn(row: HeroCarouselRow?, focusedIndexByRow: Map<String, Int>): ModernCarouselItem? {
    val items = row?.items?.list ?: return null
    return items.getOrNull((focusedIndexByRow[row.key] ?: 0).coerceIn(0, items.lastIndex.coerceAtLeast(0)))
}

/** Which card of a row was chosen before the present one, so that the way the viewer is going is known. */
internal class RowWay {
    private var row: String? = null
    private var index = -1
    private var before = -1

    fun previous(row: String, index: Int): Int {
        if (row != this.row) before = -1 else if (index != this.index) before = this.index
        this.row = row
        this.index = index
        return before
    }
}

/** Whether the last step went to a row further down (1), further up (-1) or along the same row (0). */
internal class RowsWay {
    private var row = -1
    private var index = -1
    private var way = 0

    fun moved(row: Int, index: Int): Int {
        if (row != this.row) way = if (this.row < 0) 0 else if (row > this.row) 1 else -1
        else if (index != this.index) way = 0
        this.row = row
        this.index = index
        return way
    }
}

/**
 * The titles a press away, likeliest first. [along] are those of the same row in that order, [above] and [below] the
 * ones Up and Down lead to: someone who came from another row most likely goes on the same way.
 */
internal fun <T : Any> likeliestTitles(along: List<T>, above: T?, below: T?, rowsMoved: Int): List<T> {
    if (rowsMoved == 0) return along + listOfNotNull(below, above)
    val (ahead, behind) = if (rowsMoved > 0) below to above else above to below
    return listOfNotNull(ahead, along.firstOrNull(), behind) + along.drop(1)
}

/**
 * [heroPreviewOf], made once for each title and kept while nothing it is made of changes. The page reads it for every
 * title it keeps ready each time anything is looked up, and writing out a length or a date takes the stick milliseconds.
 */
internal class HeroPreviews(private val max: Int = 24) {
    private class Kept(
        val item: ModernCarouselItem, val enriched: MetaPreview?, val facts: HeroSeriesFacts?, val language: java.util.Locale,
        val preview: HeroPreview
    )

    private val kept = object : LinkedHashMap<String, Kept>(max, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?): Boolean = size > max
    }

    fun of(item: ModernCarouselItem, enriched: MetaPreview?, seriesFacts: Map<String, HeroSeriesFacts>): HeroPreview {
        val facts = item.heroSeriesRef()?.let { seriesFacts[it.key] }
        val language = java.util.Locale.getDefault()
        kept[item.key]?.let {
            if (it.item === item && it.enriched === enriched && it.facts === facts && it.language == language) return it.preview
        }
        return heroPreviewOf(item, enriched, seriesFacts).also { kept[item.key] = Kept(item, enriched, facts, language, it) }
    }
}

/** What the page says about [item]: its looked-up details where there are any, else what its row brought. */
internal fun heroPreviewOf(
    item: ModernCarouselItem,
    enriched: MetaPreview?,
    seriesFacts: Map<String, HeroSeriesFacts>
): HeroPreview {
    if (enriched == null) {
        return item.heroSeriesRef()?.let { item.heroPreview.withSeriesFacts(seriesFacts[it.key]) } ?: item.heroPreview
    }
    return HeroPreview(
        title = enriched.name,
        logo = enriched.logo,
        description = enriched.description,
        contentTypeText = item.heroPreview.contentTypeText,
        isSeries = isSeriesType(enriched.apiType),
        yearText = extractYearText(enriched.type, enriched.releaseInfo, enriched.released) ?: item.heroPreview.yearText,
        runtimeText = formatHeroRuntime(enriched.runtime) ?: item.heroPreview.runtimeText,
        secondaryHighlightText = item.metaPreview?.scoutReason ?: enriched.scoutReason,
        imdbText = enriched.imdbRating?.let { String.format(java.util.Locale.US, "%.1f", it) },
        ageRatingText = enriched.ageRating,
        statusText = enriched.status,
        countryText = enriched.country,
        languageText = enriched.language?.uppercase(),
        genres = enriched.genres.take(3).asStable(),
        poster = enriched.poster,
        backdrop = enriched.backdropUrl,
        imageUrl = item.heroPreview.imageUrl,
        mdbListRatings = enriched.mdbListRatings,
        mdbListRatingOrder = enriched.mdbListRatingOrder,
        frozenBackdropUrl = item.heroPreview.frozenBackdropUrl,
        frozenLogoUrl = item.heroPreview.frozenLogoUrl
    )
}
