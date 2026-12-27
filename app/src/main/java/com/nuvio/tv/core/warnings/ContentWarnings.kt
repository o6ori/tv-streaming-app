package com.nuvio.tv.core.warnings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.internal.GeneratedComponentManager
import dagger.hilt.internal.GeneratedComponentManagerHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Something viewers say happens in a title, such as "a dog dies", and how many said yes and no. */
data class ContentWarning(val topic: String, val yes: Int, val no: Int)

sealed interface ContentWarningsAnswer {
    /** Empty when nobody has reported anything about the title. */
    data class Known(val warnings: List<ContentWarning>) : ContentWarningsAnswer
    /** The free key's requests are used up for now. */
    data object TooMany : ContentWarningsAnswer
    data object KeyRefused : ContentWarningsAnswer
    data object Unreachable : ContentWarningsAnswer
}

/**
 * What viewers warn about on doesthedogdie.com, read with the viewer's own free key. The key allows 10 requests a
 * minute and 1,000 a month and a title takes two, so a title is asked for only when someone opens its warnings, and
 * the answer is kept for a month.
 */
@Singleton
class ContentWarnings internal constructor(
    context: Context,
    private val client: OkHttpClient,
    private val base: HttpUrl,
    private val secrets: SecretBox,
    private val now: () -> Long
) {
    @Inject
    constructor(@ApplicationContext context: Context, client: OkHttpClient) :
        this(context, client, "https://www.doesthedogdie.com/api/v3/".toHttpUrl(), SecretBox.device, System::currentTimeMillis)

    private val keyFile: SharedPreferences by lazy { context.getSharedPreferences("dogdie_key", Context.MODE_PRIVATE) }
    private val kept: SharedPreferences by lazy { context.getSharedPreferences("content_warnings", Context.MODE_PRIVATE) }
    private val hasKeyState = MutableStateFlow(false)
    @Volatile private var quietUntil = 0L

    /** Whether there is a key; false until that has been read. */
    val hasKey: StateFlow<Boolean> = hasKeyState.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { readHasKey() }
    }

    private fun readHasKey(): Boolean =
        (!keyFile.getString(KEY, null).isNullOrBlank()).also { hasKeyState.value = it }

    suspend fun has(): Boolean = withContext(Dispatchers.IO) { readHasKey() }

    /** Keeps [typed] once the service has taken it. An empty one takes the key away. */
    suspend fun saveKey(typed: String): SetupAnswer = withContext(Dispatchers.IO) {
        val key = typed.filterNot(Char::isWhitespace)
        // A header takes plain characters only.
        if (key.any { it !in '!'..'~' }) return@withContext SetupAnswer.WRONG_SHAPE
        if (key.isNotEmpty()) {
            when (ask(key, "itemtypes")) {
                is Reply.Body -> Unit
                Reply.Refused -> return@withContext SetupAnswer.REFUSED
                else -> return@withContext SetupAnswer.UNREACHABLE
            }
        }
        keyFile.edit { if (key.isEmpty()) remove(KEY) else putString(KEY, secrets.seal(key)) }
        quietUntil = 0
        readHasKey()
        SetupAnswer.SAVED
    }

    suspend fun of(imdbId: String): ContentWarningsAnswer = withContext(Dispatchers.IO) {
        remembered(imdbId)?.let { return@withContext ContentWarningsAnswer.Known(it) }
        val key = secrets.open(keyFile.getString(KEY, null)).ifBlank { return@withContext ContentWarningsAnswer.KeyRefused }
        if (now() < quietUntil) return@withContext ContentWarningsAnswer.TooMany
        try {
            val found = when (val reply = ask(key, "items", "imdb" to imdbId)) {
                is Reply.Body -> titleIn(JSONArray(reply.text), imdbId)
                else -> return@withContext reply.problem()
            }
            val warnings = if (found == null) emptyList() else when (val reply = ask(key, "items/$found")) {
                is Reply.Body -> contentWarningsIn(JSONObject(reply.text))
                else -> return@withContext reply.problem()
            }
            remember(imdbId, warnings)
            ContentWarningsAnswer.Known(warnings)
        } catch (_: org.json.JSONException) {
            ContentWarningsAnswer.Unreachable
        }
    }

    private fun titleIn(items: JSONArray, imdbId: String): Long? =
        (0 until items.length()).map(items::getJSONObject).firstOrNull { it.optString("imdbId") == imdbId }?.getLong("id")

    private sealed interface Reply {
        data class Body(val text: String) : Reply
        data object Refused : Reply
        data object TooMany : Reply
        data object None : Reply
    }

    private fun Reply.problem(): ContentWarningsAnswer = when (this) {
        Reply.Refused -> ContentWarningsAnswer.KeyRefused
        Reply.TooMany -> ContentWarningsAnswer.TooMany
        else -> ContentWarningsAnswer.Unreachable
    }

    private suspend fun ask(key: String, path: String, vararg query: Pair<String, String>): Reply = try {
        val url = base.newBuilder().addPathSegments(path).apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
        val request = Request.Builder().url(url).header("X-API-KEY", key).header("Accept", "application/json").build()
        runInterruptible {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299 -> Reply.Body(response.body.string())
                    401, 403 -> Reply.Refused
                    429 -> {
                        val wait = response.header("Retry-After")?.trim()?.toLongOrNull()?.coerceIn(1, MAX_QUIET_S) ?: QUIET_S
                        quietUntil = now() + wait * 1_000
                        Reply.TooMany
                    }
                    else -> Reply.None
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: java.io.IOException) {
        Reply.None
    }

    private fun remembered(imdbId: String): List<ContentWarning>? {
        val json = runCatching { JSONObject(kept.getString(imdbId, null) ?: return null) }.getOrNull() ?: return null
        if (now() - json.optLong(AT) !in 0..KEEP_MS) return null
        return runCatching {
            val list = json.getJSONArray(WARNINGS)
            (0 until list.length()).map { list.getJSONArray(it) }.map { ContentWarning(it.getString(0), it.getInt(1), it.getInt(2)) }
        }.getOrNull()
    }

    private fun remember(imdbId: String, warnings: List<ContentWarning>) {
        val list = JSONArray(warnings.map { JSONArray(listOf(it.topic, it.yes, it.no)) })
        val oldest = kept.all.entries
            .sortedByDescending { (_, text) -> runCatching { JSONObject(text as String).optLong(AT) }.getOrDefault(0) }
            .drop(MAX_KEPT - 1).map { it.key }
        kept.edit {
            oldest.forEach(::remove)
            putString(imdbId, JSONObject().put(AT, now()).put(WARNINGS, list).toString())
        }
    }

    private companion object {
        const val KEY = "own"
        const val AT = "at"
        const val WARNINGS = "warnings"
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1_000
        const val MAX_KEPT = 300
        const val QUIET_S = 60L
        const val MAX_QUIET_S = 31L * 24 * 60 * 60
    }
}

/** The topics more viewers said yes to than no, what most agree on first. */
internal fun contentWarningsIn(item: JSONObject): List<ContentWarning> {
    val stats = item.optJSONArray("topicItemStats") ?: return emptyList()
    return (0 until stats.length()).mapNotNull(stats::optJSONObject)
        .map { ContentWarning(it.optString("topicName").trim(), it.optInt("yesSum"), it.optInt("noSum")) }
        .filter { it.topic.isNotEmpty() && it.yes > it.no }
        .sortedByDescending { it.yes - it.no }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ContentWarningsEntryPoint {
    fun contentWarnings(): ContentWarnings
}

/** Null only outside the app itself, in plain unit tests and previews. */
@Composable
fun rememberContentWarnings(): ContentWarnings? {
    val app = LocalContext.current.applicationContext
    return remember {
        if (app !is GeneratedComponentManager<*> && app !is GeneratedComponentManagerHolder) null
        else EntryPointAccessors.fromApplication(app, ContentWarningsEntryPoint::class.java).contentWarnings()
    }
}
