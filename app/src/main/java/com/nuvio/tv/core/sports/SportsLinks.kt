package com.nuvio.tv.core.sports

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nuvio.tv.core.link.LinkProblem
import com.nuvio.tv.core.link.SourceLink
import com.nuvio.tv.core.link.normalizeSourceLink
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A place games and channels come from. Its address often holds a key, so none of them shows it as text. */
sealed interface SportsLink {
    val url: String
    val name: String

    data class Addon(override val url: String, override val name: String) : SportsLink {
        override fun toString() = "Addon($name)"
    }

    data class Playlist(override val url: String, override val name: String) : SportsLink {
        override fun toString() = "Playlist($name)"
    }

    /** One stream that is always on. */
    data class Direct(override val url: String, override val name: String) : SportsLink {
        override fun toString() = "Direct($name)"
    }
}

/**
 * The links the owner added for sports. They are kept apart from the addons, so nothing of theirs shows up on Home,
 * in Movies or in Shows, and nothing here comes with the app.
 */
@Singleton
class SportsLinks internal constructor(
    context: Context,
    private val reader: SportsReader,
    private val secrets: SecretBox
) {
    @Inject
    constructor(@ApplicationContext context: Context, reader: SportsReader) : this(context, reader, SecretBox.device) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { load() }
    }

    private val file: SharedPreferences by lazy { context.getSharedPreferences(STORE, Context.MODE_PRIVATE) }
    private val changing = Mutex()
    private val links = MutableStateFlow<List<SportsLink>>(emptyList())
    val all: StateFlow<List<SportsLink>> = links.asStateFlow()

    suspend fun load() = changing.withLock { links.value = saved() }

    suspend fun add(typed: String): SetupAnswer {
        (normalizeSourceLink(typed) as? SourceLink.Rejected)?.let {
            return if (it.reason == LinkProblem.TORRENT) SetupAnswer.TORRENT else SetupAnswer.NOT_A_LINK
        }
        return when (val found = reader.identify(typed)) {
            is SportsReader.Identity.Found -> SetupAnswer.SAVED.also {
                change { now -> now.filterNot { it.url == found.link.url } + found.link }
            }
            SportsReader.Identity.NotSports -> SetupAnswer.NOT_SPORTS
            SportsReader.Identity.Unreachable -> SetupAnswer.UNREACHABLE
        }
    }

    suspend fun remove(link: SportsLink) = change { now -> now.filterNot { it.url == link.url } }

    private suspend fun change(how: (List<SportsLink>) -> List<SportsLink>) = withContext(Dispatchers.IO) {
        changing.withLock {
            val next = how(saved())
            val text = JSONArray(next.map { JSONObject().put("kind", kindOf(it)).put("url", it.url).put("name", it.name) }).toString()
            file.edit { if (next.isEmpty()) remove(KEY) else putString(KEY, secrets.seal(text)) }
            links.value = next
        }
    }

    private suspend fun saved(): List<SportsLink> = withContext(Dispatchers.IO) {
        val text = secrets.open(file.getString(KEY, null)).ifBlank { return@withContext emptyList() }
        runCatching {
            val list = JSONArray(text)
            (0 until list.length()).map(list::getJSONObject).mapNotNull {
                val url = it.getString("url")
                val name = it.getString("name")
                when (it.getString("kind")) {
                    "addon" -> SportsLink.Addon(url, name)
                    "playlist" -> SportsLink.Playlist(url, name)
                    "direct" -> SportsLink.Direct(url, name)
                    else -> null
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun kindOf(link: SportsLink) = when (link) {
        is SportsLink.Addon -> "addon"
        is SportsLink.Playlist -> "playlist"
        is SportsLink.Direct -> "direct"
    }

    companion object {
        const val STORE = "sports_links"
        private const val KEY = "links"
    }
}
