package com.nuvio.tv.core.catalog

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.scout.MoodRows
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import dagger.Binds
import dagger.Lazy
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * What makes Movies and Shows pages of their own: what is new, and, without rows by mood (MoodRows), one for each large genre. The titles come from the
 * lists of the user's own add-ons that can be asked for a genre or a year. HomeShelf decides which page shows which row.
 */
@Singleton
class PageRows internal constructor(
    private val addonRepository: Lazy<AddonRepository>,
    private val catalogRepository: Lazy<CatalogRepository>,
    private val name: () -> String,
    private val titleOf: (type: String, catalogId: String) -> String,
    /** Whether the pages have rows by mood; the genres are only for when they do not. */
    moods: Flow<Boolean>,
    private val today: () -> LocalDate = LocalDate::now
) : BuiltInCatalogProvider {
    @Inject
    constructor(
        addonRepository: Lazy<AddonRepository>,
        catalogRepository: Lazy<CatalogRepository>,
        moods: Lazy<MoodRows>,
        @ApplicationContext context: Context
    ) : this(
        addonRepository = addonRepository,
        catalogRepository = catalogRepository,
        name = { context.withAppLocale().getString(R.string.page_rows_name) },
        titleOf = { type, id ->
            context.withAppLocale().getString(
                if (id == NEW) (if (type == MOVIE) R.string.page_row_new_movies else R.string.page_row_new_shows)
                else GENRES.getValue(type).getValue(id.removePrefix(GENRE_PREFIX))
            )
        },
        moods = flow { emitAll(moods.get().addons.map { it.isNotEmpty() }) }
    )

    private class Source(val addon: Addon, val catalog: CatalogDescriptor)

    private val installed: Flow<List<Addon>> = flow { emitAll(addonRepository.get().getInstalledAddons()) }

    /** The rows there is a list for, by type. */
    private fun rowsFor(type: String, all: List<Addon>): List<String> =
        (listOf(NEW) + GENRES.getValue(type).keys.map { GENRE_PREFIX + it }).filter { sourcesFor(type, it, all).isNotEmpty() }

    override val addons: Flow<List<Addon>> = combine(installed, moods.distinctUntilChanged()) { all, byMood ->
        TYPES.flatMap { type -> rowsFor(type, all).filter { it == NEW || !byMood }.map { type to it } }
    }
        .distinctUntilChanged()
        .map { rows ->
            if (rows.isEmpty()) emptyList() else listOf(
                Addon(
                    id = ADDON_ID,
                    name = name(),
                    version = "1",
                    description = null,
                    logo = null,
                    baseUrl = BASE_URL,
                    catalogs = rows.map { (type, id) ->
                        CatalogDescriptor(type = ContentType.fromString(type), rawType = type, id = id, name = titleOf(type, id), showInHome = true)
                    },
                    types = rows.map { ContentType.fromString(it.first) }.distinct(),
                    resources = listOf(AddonResource(name = "catalog", types = emptyList(), idPrefixes = null))
                )
            )
        }

    override fun handles(baseUrl: String?): Boolean = baseUrl == BASE_URL

    override fun ownsAddon(addonId: String?): Boolean = addonId == ADDON_ID

    /** The lists that can be asked for this row: by genre among what is popular, by year among what is new. */
    private fun sourcesFor(type: String, id: String, all: List<Addon>): List<Source> {
        val isNew = id == NEW
        val wanted = if (isNew) years() else listOf(id.removePrefix(GENRE_PREFIX))
        val lists = if (isNew) NEW_IDS else TopTenRows.POPULAR_IDS
        return all.enabledAddons().mapNotNull { addon ->
            addon.catalogs
                .filter { catalog ->
                    catalog.apiType == type && catalog.id.lowercase() in lists &&
                        catalog.extra.any { it.name == GENRE && it.options.orEmpty().any(wanted::contains) } &&
                        catalog.extra.none { it.isRequired && it.name != GENRE }
                }
                .minByOrNull { lists.indexOf(it.id.lowercase()) }
                ?.let { Source(addon, it) }
        }
    }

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
        val sources = sourcesFor(type, catalogId, installed.first())
        val items = if (catalogId == NEW) newest(sources, type) else ask(sources, type, catalogId.removePrefix(GENRE_PREFIX))
        return CatalogRow(
            addonId = addonId,
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            catalogId = catalogId,
            catalogName = catalogName,
            type = ContentType.fromString(type),
            rawType = type,
            items = items.take(COUNT),
            hasMore = false,
            supportsSkip = false
        )
    }

    /** This year and the one before it: an add-on may not list the new year yet. */
    private fun years(): List<String> = today().year.let { listOf(it.toString(), (it - 1).toString()) }

    /** This year's titles, and last year's behind them while there are few. */
    private suspend fun newest(sources: List<Source>, type: String): List<MetaPreview> {
        val found = ArrayList<MetaPreview>()
        var problem: IOException? = null
        for (year in years()) {
            if (found.size >= FEW) break
            try {
                found += ask(sources, type, year)
            } catch (error: IOException) {
                problem = error
            }
        }
        if (found.isEmpty()) problem?.let { throw it }
        return found.distinctBy { it.id }
    }

    /** The first list that answers. */
    private suspend fun ask(sources: List<Source>, type: String, genre: String): List<MetaPreview> {
        var problem = "No list of $genre for $type"
        for (source in sources) {
            if (source.catalog.extra.none { it.name == GENRE && genre in it.options.orEmpty() }) continue
            val answer = catalogRepository.get().getCatalog(
                addonBaseUrl = source.addon.baseUrl,
                addonId = source.addon.id,
                addonName = source.addon.displayName,
                catalogId = source.catalog.id,
                catalogName = source.catalog.name,
                type = type,
                skip = 0,
                skipStep = source.catalog.skipStep(),
                extraArgs = mapOf(GENRE to genre),
                supportsSkip = source.catalog.supportsExtra("skip")
            ).first { it !is NetworkResult.Loading }
            when (answer) {
                // A title page asks the add-on the title came from, not this row.
                is NetworkResult.Success -> return answer.data.items.map { it.copy(sourceAddonBaseUrl = it.sourceAddonBaseUrl ?: source.addon.baseUrl) }
                is NetworkResult.Error -> problem = answer.message
                else -> Unit
            }
        }
        throw IOException(problem)
    }

    companion object {
        const val ADDON_ID = BuiltInCatalogs.ADDON_ID_PREFIX + "pages"
        const val NEW = "new"
        const val GENRE_PREFIX = "genre."
        const val COUNT = 40
        private const val FEW = 20
        private const val BASE_URL = BuiltInCatalogs.BASE_PREFIX + "pages"
        private const val GENRE = "genre"
        private const val MOVIE = "movie"
        private const val SERIES = "series"
        private val TYPES = listOf(MOVIE, SERIES)

        /** What add-ons call their list by year. */
        private val NEW_IDS = listOf("year", "new")

        /** The genres as the lists name them, in the order of the page. */
        private val GENRES = mapOf(
            MOVIE to linkedMapOf(
                "Action" to R.string.page_row_action,
                "Comedy" to R.string.page_row_comedy,
                "Thriller" to R.string.page_row_thriller,
                "Sci-Fi" to R.string.page_row_scifi,
                "Horror" to R.string.page_row_horror,
                "Romance" to R.string.page_row_romance,
                "Family" to R.string.page_row_family,
                "Documentary" to R.string.page_row_documentary
            ),
            SERIES to linkedMapOf(
                "Drama" to R.string.page_row_drama,
                "Comedy" to R.string.page_row_comedy,
                "Crime" to R.string.page_row_crime,
                "Sci-Fi" to R.string.page_row_scifi,
                "Animation" to R.string.page_row_animation,
                "Reality-TV" to R.string.page_row_reality,
                "Documentary" to R.string.page_row_documentary
            )
        )

        fun isPageRow(addonId: String?): Boolean = addonId == ADDON_ID

        /** Genre rows are for the page of their type; what is new is for Home too. */
        fun isGenreRow(addonId: String?, catalogId: String?): Boolean =
            isPageRow(addonId) && catalogId.orEmpty().startsWith(GENRE_PREFIX)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PageRowsModule {
    @Binds
    @IntoSet
    abstract fun provider(rows: PageRows): BuiltInCatalogProvider
}
