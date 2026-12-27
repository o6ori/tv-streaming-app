package com.nuvio.tv.core.scout

import android.content.Context
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.core.catalog.BuiltInCatalogProvider
import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import dagger.Binds
import dagger.Lazy
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The moods and themes of the For you page as rows: films on Movies, shows on Shows, both on Home. They stand below the
 * picks made for the viewer and come and go with them. HomeShelf decides which page shows which row.
 */
@Singleton
class MoodRows internal constructor(
    private val scout: ScoutCatalogProvider,
    private val detailOf: suspend (ScoutPick) -> ScoutPickDetail?,
    private val name: () -> String,
    private val titleOf: (ScoutSlice) -> String
) : BuiltInCatalogProvider {
    @Inject
    constructor(scout: ScoutCatalogProvider, finder: Lazy<ScoutPicksFinder>, @ApplicationContext context: Context) : this(
        scout = scout,
        detailOf = { finder.get().detail(it, withRating = false) },
        name = { context.withAppLocale().getString(R.string.scout_title) },
        titleOf = scout::sliceTitle
    )

    override val addons: Flow<List<Addon>> = combine(scout.addons, scout.leaveOutNow, LocaleCache.tags) { made, leftOut, _ ->
        if (made.none { addon -> addon.catalogs.any { it.id == ScoutCatalogProvider.CATALOG_PICKED } }) return@combine emptyList()
        val catalogs = ROWS.flatMap { (type, ids) ->
            ids.mapNotNull(ScoutSlices::byId).filterNot(leftOut::covers).map { slice ->
                CatalogDescriptor(type = ContentType.fromString(type), rawType = type, id = slice.id, name = titleOf(slice), showInHome = true)
            }
        }
        if (catalogs.isEmpty()) emptyList() else listOf(
            Addon(
                id = ADDON_ID,
                name = name(),
                version = "1",
                description = null,
                logo = null,
                baseUrl = BASE_URL,
                catalogs = catalogs,
                types = listOf(ContentType.MOVIE, ContentType.SERIES),
                resources = listOf(AddonResource(name = "catalog", types = emptyList(), idPrefixes = null))
            )
        )
    }.distinctUntilChanged()

    override val rowChanges: Flow<Unit> get() = scout.rowChanges

    /** Below the picks, above the lists that are the same for everyone. */
    override val defaultFirstRank: Int get() = 2
    override val defaultFirstKeys: List<String> = ROWS.flatMap { (type, ids) -> ids.map { BuiltInCatalogs.homeKey(ADDON_ID, type, it) } }

    override fun anchorFor(key: String, saved: List<String>): String? =
        defaultFirstKeys.take(defaultFirstKeys.indexOf(key).coerceAtLeast(0)).lastOrNull { it in saved }
            ?: saved.lastOrNull { it.startsWith(ScoutCatalogProvider.ADDON_ID + "_") }

    override fun handles(baseUrl: String?): Boolean = baseUrl == BASE_URL

    override fun ownsAddon(addonId: String?): Boolean = isMoodRow(addonId)

    override suspend fun catalog(
        addonBaseUrl: String,
        addonId: String,
        addonName: String,
        catalogId: String,
        catalogName: String,
        type: String,
        skip: Int,
        extraArgs: Map<String, String>,
        posterPattern: String
    ): CatalogRow {
        val slice = ScoutSlices.byId(catalogId) ?: throw IOException("No row $catalogId")
        val side = when (type) {
            MOVIE -> TmdbCollectionMediaType.MOVIE
            SERIES -> TmdbCollectionMediaType.TV
            else -> null
        }
        return CatalogRow(
            addonId = addonId,
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            catalogId = catalogId,
            catalogName = catalogName,
            type = ContentType.fromString(type),
            rawType = type,
            items = if (skip > 0) emptyList() else titles(slice, side, posterPattern),
            hasMore = false,
            supportsSkip = false
        )
    }

    /** The list lets titles through whose length it does not know, or has wrong, so a row about length looks at each. */
    private suspend fun titles(slice: ScoutSlice, side: TmdbCollectionMediaType?, posterPattern: String): List<MetaPreview> {
        val filters = if (side == TmdbCollectionMediaType.TV) slice.tv else slice.movie
        val most = filters?.withRuntimeLte ?: return scout.sliceItems(slice, side, posterPattern, 1)
        val listed = scout.sliceItems(slice, side, posterPattern, LENGTH_PAGES)
        val fitting = ArrayList<MetaPreview>()
        var known = 0
        for (few in listed.chunked(AT_ONCE)) {
            val lengths = coroutineScope { few.map { async { minutesOf(it) } }.awaitAll() }
            known += lengths.count { it != null }
            few.zip(lengths).forEach { (title, minutes) -> if (minutes != null && minutes <= most) fitting += title }
            if (fitting.size >= ENOUGH) break
        }
        if (listed.isNotEmpty() && known == 0) throw IOException("No length of a title in ${slice.id} could be read")
        return fitting
    }

    private suspend fun minutesOf(title: MetaPreview): Int? {
        val id = title.id.removePrefix("tmdb:").toIntOrNull() ?: return null
        return detailOf(ScoutPick(id, title.apiType != MOVIE, title.name))?.minutes?.takeIf { it > 0 }
    }

    companion object {
        private const val LENGTH_PAGES = 3
        private const val AT_ONCE = 6
        private const val ENOUGH = 20
        const val ADDON_ID = BuiltInCatalogs.ADDON_ID_PREFIX + "moods"
        const val BASE_URL = BuiltInCatalogs.BASE_PREFIX + "moods"

        /** Rows of films and shows together, as the picks have it. */
        const val BOTH = "scout"
        private const val MOVIE = "movie"
        private const val SERIES = "series"

        private val ROWS = linkedMapOf(
            BOTH to listOf("mood_feel_good", "mood_edge", "mood_mind", "mood_laugh", "theme_true", "acclaim_crowd"),
            MOVIE to listOf(
                "mood_feel_good", "mood_edge", "mood_laugh", "mood_action", "mood_mind", "length_90",
                "theme_true", "mood_scary", "mood_romantic", "theme_heist", "acclaim_crowd"
            ),
            SERIES to listOf(
                "mood_feel_good", "mood_edge", "mood_laugh", "mood_mind", "length_quick_episode", "theme_miniseries",
                "mood_dark", "theme_true", "mood_epic", "theme_whodunit", "acclaim_crowd"
            )
        )

        fun isMoodRow(addonId: String?): Boolean = addonId == ADDON_ID
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class MoodRowsModule {
    @Binds
    @IntoSet
    abstract fun provider(rows: MoodRows): BuiltInCatalogProvider
}
