package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.catalog.PageRows
import com.nuvio.tv.core.catalog.TopTenRows
import com.nuvio.tv.core.scout.MoodRows
import com.nuvio.tv.core.scout.ScoutCatalogProvider
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.util.asStable

/** The menu pages built from Home's rows. Movies and Shows are Home with only the rows of their kind. */
enum class HomeShelf(val route: String) {
    HOME(Screen.Home.route),
    MOVIES(Screen.Movies.route),
    SHOWS(Screen.Shows.route);

    /** Whether a row or title of this addon type belongs on the page. */
    fun holds(apiType: String?): Boolean = when (this) {
        HOME -> true
        MOVIES -> apiType.equals("movie", ignoreCase = true)
        // "tv" is what addons call live channels.
        SHOWS -> !apiType.equals("tv", ignoreCase = true) && isSeriesLikeType(apiType)
    }

    companion object {
        /** The page fills the screen behind the menu, as Home does. */
        fun isShelfRoute(route: String?): Boolean = entries.any { it.route == route }
    }
}

/** The add-on every new installation starts with. Its lists by type are what Movies and Shows are made of. */
private const val STARTER_ADDON = "com.linvo.cinemeta"

/**
 * Home mixes films and shows. A Top 10, a genre or a mood of one kind and the starter add-on's own lists stand on the
 * page of their type only; what the viewer added themselves is on Home too.
 */
private fun belongsOnHome(addonId: String?, catalogId: String?, apiType: String?): Boolean =
    addonId != STARTER_ADDON && !TopTenRows.isTopTen(addonId) && !PageRows.isGenreRow(addonId, catalogId) &&
        !(MoodRows.isMoodRow(addonId) && !apiType.equals(MoodRows.BOTH, ignoreCase = true))

/** What was left half watched and what comes out soon: Home's alone. */
private fun HeroCarouselRow.isHomeOnly(): Boolean = key == MODERN_CONTINUE_WATCHING_ROW_KEY || key == MODERN_UPCOMING_ROW_KEY

/** Picks that mix films and shows and have a part of them on the page of each type. */
private fun HeroCarouselRow.isShared(): Boolean = addonId == ScoutCatalogProvider.ADDON_ID

/** Where a row goes on Movies and Shows; rows of the same place keep Home's order. */
private fun HeroCarouselRow.place(): Int = when {
    TopTenRows.isTopTen(addonId) -> 0
    addonId == ScoutCatalogProvider.ADDON_ID -> if (catalogId == ScoutCatalogProvider.CATALOG_GEMS) 4 else 1
    PageRows.isGenreRow(addonId, catalogId) -> 6
    PageRows.isPageRow(addonId) -> 2
    MoodRows.isMoodRow(addonId) -> 3
    else -> 5
}

private val ModernCarouselItem.apiType: String?
    get() = when (val held = payload) {
        is ModernPayload.Catalog -> held.itemType
        is ModernPayload.ContinueWatching -> when (val item = held.item) {
            is ContinueWatchingItem.InProgress -> item.progress.contentType
            is ContinueWatchingItem.NextUp -> item.info.contentType
        }
        is ModernPayload.CollectionFolder -> null
    }

/** Fewer than this of a mixed row's titles are no row of their own. */
private const val FEWEST_PICKS = 4

/** Makes a page of Home's rows, and gives back the rows it made before for as long as what they came from is the same. */
internal class ShelfRows(private val shelf: HomeShelf) {
    private class Made(val from: HeroCarouselRow, val without: Set<String>, val row: HeroCarouselRow?)

    private var made = HashMap<String, Made>()

    fun of(all: ModernHomePresentationState): ModernHomePresentationState {
        val rows = all.rows.list
        if (shelf == HomeShelf.HOME) {
            val kept = rows.filter { belongsOnHome(it.addonId, it.catalogId, it.apiType) }
            return if (kept.size == rows.size) all else state(kept)
        }
        val topTen = rows.firstOrNull { TopTenRows.isTopTen(it.addonId) && shelf.holds(it.apiType) && !it.isLoading }
            ?.items?.list?.mapNotNullTo(HashSet()) { (it.payload as? ModernPayload.Catalog)?.itemId }.orEmpty()
        val now = HashMap<String, Made>()
        val kept = rows.sortedBy { it.place() }.mapNotNull { row ->
            // The starter add-on's popular list begins with the very titles of the Top 10 above it.
            val without = if (row.addonId == STARTER_ADDON) topTen else emptySet()
            val before = made[row.key]?.takeIf { it.from === row && it.without == without }
            (before ?: Made(row, without, make(row, without))).also { now[row.key] = it }.row
        }
        made = now
        return state(kept)
    }

    private fun make(row: HeroCarouselRow, without: Set<String>): HeroCarouselRow? {
        if (row.isHomeOnly()) return null
        val shared = row.isShared()
        if (!shared && !shelf.holds(row.apiType)) return null
        val items = row.items.list.filter { item ->
            (!shared || shelf.holds(item.apiType)) && (without.isEmpty() || (item.payload as? ModernPayload.Catalog)?.itemId !in without)
        }
        if (shared && !row.isLoading && items.size < FEWEST_PICKS) return null
        if (items.isEmpty() && row.items.list.isNotEmpty()) return null
        val title = row.titleOnItsPage ?: row.title
        return if (items.size == row.items.list.size && title == row.title) row
        else row.copy(title = title, items = if (items.size == row.items.list.size) row.items else items.asStable())
    }

    private fun state(rows: List<HeroCarouselRow>) =
        ModernHomePresentationState(rows = rows.asStable(), lookups = buildCarouselRowLookups(rows))
}

internal fun ModernHomePresentationState.onShelf(shelf: HomeShelf): ModernHomePresentationState = ShelfRows(shelf).of(this)

internal fun HomeUiState.onShelf(shelf: HomeShelf): HomeUiState {
    if (shelf == HomeShelf.HOME) {
        if (catalogRows.all { belongsOnHome(it.addonId, it.catalogId, it.apiType) } &&
            homeRows.none { it is HomeRow.PlaceholderCatalog && !belongsOnHome(it.addonId, it.catalogId, it.apiType) }
        ) return this
        return copy(
            homeRows = homeRows.filter { row ->
                when (row) {
                    is HomeRow.Catalog -> belongsOnHome(row.row.addonId, row.row.catalogId, row.row.apiType)
                    is HomeRow.PlaceholderCatalog -> belongsOnHome(row.addonId, row.catalogId, row.apiType)
                    is HomeRow.CollectionRow -> true
                }
            },
            catalogRows = catalogRows.filter { belongsOnHome(it.addonId, it.catalogId, it.apiType) }
        )
    }
    return copy(
        homeRows = homeRows.filter { row ->
            when (row) {
                is HomeRow.Catalog -> shelf.holds(row.row.apiType)
                is HomeRow.PlaceholderCatalog -> shelf.holds(row.apiType)
                is HomeRow.CollectionRow -> false
            }
        },
        catalogRows = catalogRows.filter { shelf.holds(it.apiType) },
        heroItems = heroItems.filter { shelf.holds(it.apiType) },
        continueWatchingItems = emptyList(),
        upcomingItems = emptyList(),
        comingUpItems = emptyList()
    )
}
