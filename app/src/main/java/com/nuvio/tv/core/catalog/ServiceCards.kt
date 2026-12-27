package com.nuvio.tv.core.catalog

import android.content.Context
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.core.image.ServiceCardArt
import com.nuvio.tv.core.scout.scoutRegion
import com.nuvio.tv.core.tmdb.TmdbKey
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.TmdbCollectionFilters
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSort
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TmdbCollectionSourceType
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull

/** A streaming service and the numbers TMDB knows it by; some have one per plan or country. */
internal enum class StreamingService(val shownName: String, val colour: Int, vararg val ids: Int) {
    NETFLIX("Netflix", 0xFFC11119.toInt(), 8),
    PRIME_VIDEO("Prime Video", 0xFF1283C4.toInt(), 9, 119),
    DISNEY_PLUS("Disney+", 0xFF1B3FA8.toInt(), 337),
    HBO_MAX("HBO Max", 0xFF6A2BD9.toInt(), 1899),
    HULU("Hulu", 0xFF12A86B.toInt(), 15),
    APPLE_TV("Apple TV", 0xFF5B6270.toInt(), 350),
    PARAMOUNT_PLUS("Paramount+", 0xFF0B5CF0.toInt(), 531, 2303, 2616),
    PEACOCK("Peacock", 0xFFC98A12.toInt(), 386, 387),
    CRUNCHYROLL("Crunchyroll", 0xFFE8681A.toInt(), 283)
}

/** The services TMDB has in a country, with their numbers there; all of them when it could not say. */
internal fun servicesIn(offered: Set<Int>?): List<Pair<StreamingService, List<Int>>> = StreamingService.entries.mapNotNull { service ->
    val ids = if (offered == null) service.ids.toList() else service.ids.filter { it in offered }
    if (ids.isEmpty()) null else service to ids
}

/** The rows of a service's page, in their order. */
internal enum class ServiceRow(val title: Int, val media: TmdbCollectionMediaType, val sort: TmdbCollectionSort, val votes: Int? = null, val alreadyOut: Boolean = false) {
    POPULAR_SHOWS(R.string.service_row_popular_shows, TmdbCollectionMediaType.TV, TmdbCollectionSort.POPULAR_DESC),
    POPULAR_MOVIES(R.string.service_row_popular_movies, TmdbCollectionMediaType.MOVIE, TmdbCollectionSort.POPULAR_DESC),
    NEW_SHOWS(R.string.service_row_new_shows, TmdbCollectionMediaType.TV, TmdbCollectionSort.FIRST_AIR_DATE_DESC, votes = 20, alreadyOut = true),
    NEW_MOVIES(R.string.service_row_new_movies, TmdbCollectionMediaType.MOVIE, TmdbCollectionSort.RELEASE_DATE_DESC, votes = 20, alreadyOut = true),
    TOP_SHOWS(R.string.service_row_top_shows, TmdbCollectionMediaType.TV, TmdbCollectionSort.VOTE_AVERAGE_DESC, votes = 300),
    TOP_MOVIES(R.string.service_row_top_movies, TmdbCollectionMediaType.MOVIE, TmdbCollectionSort.VOTE_AVERAGE_DESC, votes = 300)
}

/** "Streaming services" on Home: a card each, opening a page of rows of what is there. It needs a TMDB key. */
@Singleton
class ServiceCards internal constructor(
    keys: Flow<String>,
    private val region: () -> String,
    private val words: () -> Words,
    private val offered: suspend (key: String, region: String) -> Set<Int>?,
    languages: Flow<*> = flowOf(Unit),
    /** A scene of what is popular at each service; those saved from before first, then the fresh ones. */
    private val scenes: (key: String, region: String, services: List<Pair<StreamingService, List<Int>>>) -> Flow<Map<StreamingService, String>> = { _, _, _ -> flowOf(emptyMap()) },
    private val today: () -> LocalDate = LocalDate::now
) : BuiltInCatalogProvider {
    internal class Words(val title: String, val rows: Map<ServiceRow, String>)

    @Inject
    constructor(@ApplicationContext context: Context, tmdbApi: TmdbApi) : this(
        keys = TmdbKey.values,
        region = ::scoutRegion,
        words = {
            context.withAppLocale().run {
                Words(getString(R.string.service_cards_title), ServiceRow.entries.associateWith { getString(it.title) })
            }
        },
        offered = OfferedServices(context, tmdbApi)::invoke,
        languages = LocaleCache.tags,
        scenes = ServiceScenes(context, tmdbApi)::invoke
    )

    override val addons: Flow<List<Addon>> = flowOf(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    override val collections: Flow<List<Collection>> = combine(keys.distinctUntilChanged(), languages) { key, _ -> key }
        .transformLatest { key ->
            // Home waits for every provider's first word, so the answer from TMDB must not hold it up.
            emit(emptyList())
            if (key.isBlank()) return@transformLatest
            val here = region().ifBlank { "US" }
            val services = servicesIn(offered(key, here))
            if (services.isNotEmpty()) scenes(key, here, services).collect { pictures -> emit(listOf(collection(services, here, words(), pictures).also { last = it })) }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    /** A card's page asks once and at once, so it gets the row as Home last had it. */
    @Volatile private var last: Collection? = null

    override fun collectionForFolders(collectionId: String): Collection? {
        if (collectionId != COLLECTION_ID) return null
        // "Already out" is as of now, and the row on Home may be from days ago.
        return last?.let { row -> row.copy(folders = row.folders.map(::asOfToday)) } ?: collection(servicesIn(null), region().ifBlank { "US" }, words())
    }

    private fun asOfToday(folder: CollectionFolder) = folder.copy(sources = folder.sources.map { source ->
        if (source is TmdbCollectionSource && source.filters.releaseDateLte != null) source.copy(filters = source.filters.copy(releaseDateLte = today().toString())) else source
    })

    override val defaultFirstRank: Int get() = 6
    override val defaultFirstKeys: List<String> = listOf(HOME_KEY)

    /** Below the Top 10 rows, also when Home was put in order before there was a key. */
    override fun anchorFor(key: String, saved: List<String>): String? =
        saved.lastOrNull { TopTenRows.isTopTen(it.substringBefore('_')) }

    private fun collection(services: List<Pair<StreamingService, List<Int>>>, region: String, words: Words, scenes: Map<StreamingService, String> = emptyMap()) = Collection(
        id = COLLECTION_ID,
        title = words.title,
        showAllTab = false,
        viewMode = FolderViewMode.FOLLOW_LAYOUT,
        folders = services.map { (service, ids) ->
            CollectionFolder(
                id = service.name.lowercase(),
                title = service.shownName,
                coverImageUrl = ServiceCardArt.card(service.shownName, service.colour, scenes[service]),
                heroBackdropUrl = ServiceCardArt.wide(service.colour, scenes[service]),
                tileShape = PosterShape.POSTER,
                sources = ServiceRow.entries.map { row -> source(row, ids, region, words) }
            )
        }
    )

    private fun source(row: ServiceRow, ids: List<Int>, region: String, words: Words) = TmdbCollectionSource(
        sourceType = TmdbCollectionSourceType.DISCOVER,
        title = words.rows.getValue(row),
        mediaType = row.media,
        sortBy = row.sort.value,
        filters = TmdbCollectionFilters(
            watchRegion = region,
            withWatchProviders = ids.joinToString("|"),
            voteCountGte = row.votes,
            releaseDateLte = if (row.alreadyOut) today().toString() else null
        )
    )

    override fun handles(baseUrl: String?): Boolean = false

    override fun ownsAddon(addonId: String?): Boolean = false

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
    ): CatalogRow = CatalogRow(
        addonId = addonId,
        addonName = addonName,
        addonBaseUrl = addonBaseUrl,
        catalogId = catalogId,
        catalogName = catalogName,
        type = ContentType.UNKNOWN,
        rawType = type,
        items = emptyList(),
        hasMore = false,
        supportsSkip = false
    )

    companion object {
        const val COLLECTION_ID = "streaming_services"
        const val HOME_KEY = "collection_$COLLECTION_ID"
    }
}

/** The services of a country, asked once a week; null when TMDB has never said. */
internal class OfferedServices(private val context: Context, private val api: TmdbApi, private val now: () -> Long = System::currentTimeMillis) {
    suspend operator fun invoke(key: String, region: String): Set<Int>? {
        val prefs = context.getSharedPreferences("service_cards", Context.MODE_PRIVATE)
        val saved = prefs.getStringSet(region, null)?.mapNotNull(String::toIntOrNull)?.toSet()
        if (saved != null && now() - prefs.getLong("$region.at", 0L) in 0..WEEK_MS) return saved
        val asked = try {
            withTimeoutOrNull(ANSWER_MS) { api.getWatchProviders(key, region).body() }?.results?.mapNotNull { it.id }?.toSet()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        if (asked.isNullOrEmpty()) return saved
        prefs.edit().putStringSet(region, asked.map(Int::toString).toSet()).putLong("$region.at", now()).apply()
        return asked
    }

    private companion object {
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val ANSWER_MS = 6_000L
    }
}

/** The scene of a service: the backdrop of its most popular show that no other service has taken. Asked once a week. */
internal class ServiceScenes(private val context: Context, private val api: TmdbApi, private val now: () -> Long = System::currentTimeMillis) {
    operator fun invoke(key: String, region: String, services: List<Pair<StreamingService, List<Int>>>): Flow<Map<StreamingService, String>> = flow {
        val prefs = context.getSharedPreferences("service_scenes", Context.MODE_PRIVATE)
        val saved = services.mapNotNull { (service, _) -> prefs.getString("$region.${service.name}", null)?.let { service to it } }.toMap()
        emit(saved)
        if (saved.isNotEmpty() && now() - prefs.getLong("$region.at", 0L) in 0..WEEK_MS) return@flow
        val popular = coroutineScope { services.map { (service, ids) -> async { service to backdrops(key, region, ids) } }.awaitAll() }
        val fresh = pick(popular)
        if (fresh.isEmpty()) return@flow
        prefs.edit().apply { fresh.forEach { (service, scene) -> putString("$region.${service.name}", scene) } }.putLong("$region.at", now()).apply()
        emit(saved + fresh)
    }

    private suspend fun backdrops(key: String, region: String, ids: List<Int>): List<String> = try {
        withTimeoutOrNull(ANSWER_MS) {
            api.discoverTv(key, sortBy = "popularity.desc", voteCountGte = 50, watchRegion = region, withWatchProviders = ids.joinToString("|"),
                withoutGenres = "10763,10764,10766,10767").body()
        }?.results?.mapNotNull { it.backdropPath }.orEmpty()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        private const val ANSWER_MS = 8_000L

        /** One show can be popular at two services; each gets a scene of its own. */
        internal fun pick(popular: List<Pair<StreamingService, List<String>>>): Map<StreamingService, String> {
            val taken = HashSet<String>()
            return popular.mapNotNull { (service, paths) -> paths.firstOrNull(taken::add)?.let { service to "https://image.tmdb.org/t/p/w1280$it" } }.toMap()
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceCardsModule {
    @Binds
    @IntoSet
    abstract fun provider(cards: ServiceCards): BuiltInCatalogProvider
}
