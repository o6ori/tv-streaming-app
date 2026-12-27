package com.nuvio.tv.data.local

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.domain.model.HiddenTitle
import com.nuvio.tv.domain.model.HiddenTitles
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.isSeriesLikeType
import dagger.Lazy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.hilt.internal.GeneratedComponentManager
import dagger.hilt.internal.GeneratedComponentManagerHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Which titles each profile has hidden, on this box. */
@Singleton
class HiddenTitlesStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val tmdbService: Lazy<TmdbService>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Null until the profile's list has been read. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val hidden: StateFlow<HiddenTitles?> = profileManager.activeProfileId
        .flatMapLatest { profileId ->
            factory.get(profileId, FEATURE).data
                .map<_, HiddenTitles?> { prefs -> decode(prefs[KEY]) }
                .onStart { emit(null) }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The list, waiting briefly for it so a hidden title does not flash up when a page is first built. */
    suspend fun current(): HiddenTitles? =
        hidden.value ?: withTimeoutOrNull(READ_WAIT_MS) { hidden.filterNotNull().first() }

    /** What [profileId] has hidden, whichever profile is watching. */
    suspend fun of(profileId: Int): HiddenTitles = decode(factory.get(profileId, FEATURE).data.first()[KEY])

    /** Hides [item] at once, then adds the other ids add-ons may give it. */
    fun hide(item: MetaPreview, alsoKnownAs: Collection<String?> = emptyList()) {
        val profileId = profileManager.activeProfileId.value
        scope.launch {
            val series = isSeriesLikeType(item.apiType)
            val ids = (listOf(item.id, item.imdbId) + alsoKnownAs).filterNotNull().filter { it.isNotBlank() }.toSet()
            change(profileId) { list -> list.hiding(HiddenTitle(item.id, series, item.name, ids)) }
            val more = otherIds(ids, series)
            if (more.isNotEmpty()) {
                change(profileId) { list ->
                    HiddenTitles(list.titles.map { if (it.id == item.id && it.series == series) it.copy(ids = it.ids + more) else it })
                }
            }
        }
    }

    fun show(title: HiddenTitle) {
        val profileId = profileManager.activeProfileId.value
        scope.launch { change(profileId) { list -> HiddenTitles(list.titles.filterNot { it.id == title.id && it.series == title.series }) } }
    }

    private suspend fun otherIds(ids: Set<String>, series: Boolean): Set<String> {
        val type = if (series) "tv" else "movie"
        val tmdb = ids.firstNotNullOfOrNull { it.takeIf { id -> id.startsWith("tmdb:") }?.substringAfterLast(':')?.toIntOrNull() }
        val imdb = ids.firstOrNull { it.startsWith("tt") }
        val found = when {
            imdb == null && tmdb != null -> runCatching { tmdbService.get().tmdbToImdb(tmdb, type) }.getOrNull()
            imdb != null && tmdb == null -> runCatching { tmdbService.get().ensureTmdbId(imdb, type) }.getOrNull()?.let { "tmdb:$it" }
            else -> null
        }
        return setOfNotNull(found?.takeIf { it.isNotBlank() }) - ids
    }

    private suspend fun change(profileId: Int, edit: (HiddenTitles) -> HiddenTitles) {
        factory.get(profileId, FEATURE).edit { prefs -> prefs[KEY] = encode(edit(decode(prefs[KEY]))) }
    }

    companion object {
        private const val FEATURE = "hidden_titles"
        private const val READ_WAIT_MS = 1_000L
        private val KEY = stringPreferencesKey("titles")

        internal fun HiddenTitles.hiding(title: HiddenTitle): HiddenTitles {
            val same = titles.filter { it.series == title.series && it.ids.any(title.ids::contains) }
            return HiddenTitles(listOf(title.copy(ids = title.ids + same.flatMap { it.ids })) + (titles - same.toSet()))
        }

        internal fun encode(hidden: HiddenTitles): String = JSONArray(
            hidden.titles.map { title ->
                JSONObject().put("id", title.id).put("series", title.series).put("name", title.name)
                    .put("ids", JSONArray(title.ids.toList()))
            }
        ).toString()

        internal fun decode(text: String?): HiddenTitles {
            val list = runCatching { JSONArray(text.orEmpty()) }.getOrNull() ?: return HiddenTitles()
            return HiddenTitles((0 until list.length()).mapNotNull { index ->
                runCatching {
                    val json = list.getJSONObject(index)
                    val ids = json.getJSONArray("ids")
                    HiddenTitle(
                        id = json.getString("id"),
                        series = json.getBoolean("series"),
                        name = json.getString("name"),
                        ids = (0 until ids.length()).mapTo(LinkedHashSet()) { ids.getString(it) }
                    )
                }.getOrNull()
            })
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HiddenTitlesEntryPoint {
    fun hiddenTitles(): HiddenTitlesStore
}

/** Null only outside the app itself, in plain unit tests and previews. */
fun hiddenTitlesOrNull(context: Context): HiddenTitlesStore? {
    val app = runCatching { context.applicationContext }.getOrNull()
    if (app !is GeneratedComponentManager<*> && app !is GeneratedComponentManagerHolder) return null
    return EntryPointAccessors.fromApplication(app, HiddenTitlesEntryPoint::class.java).hiddenTitles()
}

@Composable
fun rememberHiddenTitles(): HiddenTitles? {
    val context = LocalContext.current
    val flow = remember(context) { hiddenTitlesOrNull(context)?.hidden ?: MutableStateFlow<HiddenTitles?>(null) }
    val hidden by flow.collectAsStateWithLifecycle()
    return hidden
}
