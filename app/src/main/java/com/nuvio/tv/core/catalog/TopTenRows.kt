package com.nuvio.tv.core.catalog

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.AddonResource
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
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
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * "Top 10 movies" and "Top 10 shows": the first ten titles of the popular lists the user's own
 * add-ons bring, in the add-on's order.
 */
@Singleton
class TopTenRows internal constructor(
    private val addonRepository: Lazy<AddonRepository>,
    private val catalogRepository: Lazy<CatalogRepository>,
    private val name: String,
    private val titleOf: (type: String) -> String
) : BuiltInCatalogProvider {
    @Inject
    constructor(
        addonRepository: Lazy<AddonRepository>,
        catalogRepository: Lazy<CatalogRepository>,
        @ApplicationContext context: Context
    ) : this(
        addonRepository = addonRepository,
        catalogRepository = catalogRepository,
        name = context.getString(R.string.top_ten_name),
        titleOf = { type -> context.getString(if (type == MOVIE) R.string.top_ten_movies else R.string.top_ten_shows) }
    )

    private class Source(val addon: Addon, val catalog: CatalogDescriptor)

    private val installed: Flow<List<Addon>> = flow { emitAll(addonRepository.get().getInstalledAddons()) }

    override val addons: Flow<List<Addon>> = installed
        .map { all -> TYPES.filter { sourcesFor(it, all).isNotEmpty() } }
        .distinctUntilChanged()
        .map { types ->
            if (types.isEmpty()) emptyList() else listOf(
                Addon(
                    id = ADDON_ID,
                    name = name,
                    version = "1",
                    description = null,
                    logo = null,
                    baseUrl = BASE_URL,
                    catalogs = types.map { type ->
                        CatalogDescriptor(
                            type = ContentType.fromString(type), rawType = type, id = CATALOG_ID, name = titleOf(type), showInHome = true
                        )
                    },
                    types = types.map(ContentType::fromString),
                    resources = listOf(AddonResource(name = "catalog", types = emptyList(), idPrefixes = null))
                )
            )
        }

    /** Below anything made for this profile, above the add-ons' own rows. */
    override val defaultFirstRank: Int get() = 5
    override val defaultFirstKeys: List<String> = TYPES.map { BuiltInCatalogs.homeKey(ADDON_ID, it, CATALOG_ID) }

    override fun handles(baseUrl: String?): Boolean = baseUrl == BASE_URL

    override fun ownsAddon(addonId: String?): Boolean = isTopTen(addonId)

    private fun sourcesFor(type: String, all: List<Addon>): List<Source> = all.enabledAddons().mapNotNull { addon ->
        addon.catalogs
            .filter { it.apiType == type && it.id.lowercase() in POPULAR_IDS && it.extra.none { extra -> extra.isRequired } }
            .minByOrNull { POPULAR_IDS.indexOf(it.id.lowercase()) }
            ?.let { Source(addon, it) }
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
        var problem = "No popular list for $type"
        val (source, items) = sourcesFor(type, installed.first()).firstNotNullOfOrNull { source ->
            val answer = catalogRepository.get().getCatalog(
                addonBaseUrl = source.addon.baseUrl,
                addonId = source.addon.id,
                addonName = source.addon.displayName,
                catalogId = source.catalog.id,
                catalogName = source.catalog.name,
                type = type,
                skip = 0,
                skipStep = source.catalog.skipStep(),
                supportsSkip = source.catalog.supportsExtra("skip")
            ).first { it !is NetworkResult.Loading }
            if (answer is NetworkResult.Error) problem = answer.message
            (answer as? NetworkResult.Success)?.let { source to it.data.items }
        } ?: throw IOException(problem)
        return CatalogRow(
            addonId = addonId,
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            catalogId = catalogId,
            catalogName = catalogName,
            type = ContentType.fromString(type),
            rawType = type,
            // A title page asks the add-on the title came from, not this row.
            items = items.take(COUNT).map { it.copy(sourceAddonBaseUrl = it.sourceAddonBaseUrl ?: source.addon.baseUrl) },
            hasMore = false,
            supportsSkip = false
        )
    }

    companion object {
        const val ADDON_ID = BuiltInCatalogs.ADDON_ID_PREFIX + "topten"
        const val COUNT = 10
        private const val BASE_URL = BuiltInCatalogs.BASE_PREFIX + "topten"
        private const val CATALOG_ID = "topten"
        private const val MOVIE = "movie"
        private val TYPES = listOf(MOVIE, "series")

        /** What add-ons call their list of the moment, the one closest to "now" first. */
        internal val POPULAR_IDS = listOf("trending", "top", "popular", "mostpopular")

        fun isTopTen(addonId: String?): Boolean = addonId == ADDON_ID
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TopTenRowsModule {
    @Binds
    @IntoSet
    abstract fun provider(rows: TopTenRows): BuiltInCatalogProvider
}
