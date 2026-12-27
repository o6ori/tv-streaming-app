package com.nuvio.tv.core.plugin

import com.nuvio.tv.domain.model.LocalScraperResult
import com.nuvio.tv.domain.model.NewRepoProviders
import com.nuvio.tv.domain.model.PluginRepository
import com.nuvio.tv.domain.model.RemotePluginInfo
import com.nuvio.tv.domain.model.ScraperInfo
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloadable code extensions are not part of this app: sources come from debrid services, addons and direct links.
 * The shared code still asks for extension results, and always gets none.
 */
@Singleton
class PluginManager @Inject constructor() {
    val repositories: Flow<List<PluginRepository>> = flowOf(emptyList())
    val scrapers: Flow<List<ScraperInfo>> = flowOf(emptyList())
    val enabledScrapers: Flow<List<ScraperInfo>> = flowOf(emptyList())
    val pluginsEnabled: Flow<Boolean> = flowOf(false)
    val groupStreamsByRepository: Flow<Boolean> = flowOf(false)
    val syncedReposToReview: Flow<Set<String>> = flowOf(emptySet())
    val lastOutcomes: StateFlow<Map<String, PluginRunOutcome>> = MutableStateFlow(emptyMap())
    var isSyncingFromRemote = false

    fun aliasSearch(contentKey: String, tmdbId: String, mediaType: String, season: Int?, episode: Int?) = Unit
    fun searchSummary(contentKey: String): Flow<PluginSearchSummary?> = flowOf(null)
    fun flushPendingSync() = Unit
    fun discardPendingSync() = Unit
    fun recordPluginProviderPlay(stream: Stream) = Unit
    fun recordPluginProviderPlay(bingeGroup: String?) = Unit

    suspend fun acknowledgeSyncedRepos() = Unit
    suspend fun acknowledgeSyncedRepo(repoId: String) = Unit
    suspend fun removeRepository(repoId: String) = Unit
    suspend fun refreshAllRepositories() = Unit
    suspend fun toggleScraper(scraperId: String, enabled: Boolean) = Unit
    suspend fun setProvidersForRepo(repoId: String, enabledIds: Set<String>) = Unit
    suspend fun toggleAllScrapersForRepo(repoId: String, enabled: Boolean) = Unit
    suspend fun setPluginsEnabled(enabled: Boolean) = Unit
    suspend fun setGroupStreamsByRepository(enabled: Boolean) = Unit

    @JvmName("reconcileWithRemotePlugins")
    suspend fun reconcileWithRemoteRepoUrls(remotePlugins: List<RemotePluginInfo>, removeMissingLocal: Boolean = true) = Unit
    suspend fun reconcileWithRemoteRepoUrls(remoteUrls: List<String>, removeMissingLocal: Boolean = true) = Unit

    suspend fun addRepository(
        manifestUrl: String,
        providers: NewRepoProviders = NewRepoProviders.NORMAL
    ): Result<PluginRepository> = unsupported()

    suspend fun refreshRepository(repoId: String): Result<Unit> = unsupported()

    suspend fun testScraper(scraperId: String): Result<Pair<List<LocalScraperResult>, TestDiagnostics>> = unsupported()

    fun executeScrapersStreaming(
        tmdbId: String,
        mediaType: String,
        season: Int? = null,
        episode: Int? = null,
        priorityBingeGroup: String? = null,
        preferredPluginOnly: Boolean = false,
        linkTimeLimitMs: Long? = null
    ): Flow<Pair<ScraperInfo, List<LocalScraperResult>>> = emptyFlow()

    private fun <T> unsupported(): Result<T> =
        Result.failure(UnsupportedOperationException("Extensions are not supported"))
}
