package com.nuvio.tv.core.tracking

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** What Trakt calls an app. Trakt needs only the id; [secret] is one saved before 1.0, from when it still gave them out. */
data class TraktApp(val id: String, val secret: String?)

/**
 * The ids Trakt and Simkl know this app by. The owner registers the app with each service and pastes them on the phone
 * page, so none are built in. Without one, that service cannot be signed in to and says so.
 */
@Singleton
class TrackerApps internal constructor(
    context: Context,
    private val client: OkHttpClient,
    private val traktBase: HttpUrl,
    private val simklBase: HttpUrl,
    private val secrets: SecretBox
) {
    @Inject
    constructor(@ApplicationContext context: Context, client: OkHttpClient) : this(
        context, client,
        BuildConfig.TRAKT_API_URL.ifBlank { "https://api.trakt.tv/" }.toHttpUrl(),
        "https://api.simkl.com/".toHttpUrl(),
        SecretBox.device
    )

    private val file: SharedPreferences by lazy { context.getSharedPreferences("tracker_apps", Context.MODE_PRIVATE) }
    private val saves = MutableStateFlow(0)

    /** Moves on each time an id is saved. */
    val changes: StateFlow<Int> = saves.asStateFlow()

    init {
        // The secure hardware is slow the first time; after this both answer at once.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { trakt(); simklId() }
    }

    fun trakt(): TraktApp? {
        val id = read(TRAKT_ID).ifEmpty { return null }
        return TraktApp(id, read(TRAKT_SECRET).ifEmpty { null })
    }

    /** Empty when there is none. */
    fun simklId(): String = read(SIMKL_ID)

    private fun read(name: String) = secrets.open(file.getString(name, null))

    suspend fun saveTrakt(id: String): SetupAnswer {
        val typed = id.trim()
        if (!typed.isPlain()) return SetupAnswer.WRONG_SHAPE
        val request = Request.Builder().url(traktBase.newBuilder().addPathSegments("genres/movies").build())
            .header("trakt-api-key", typed).header("trakt-api-version", "2")
        val answer = tried(request) { true }
        if (answer == SetupAnswer.SAVED) save(TRAKT_ID to typed, TRAKT_SECRET to null)
        return answer
    }

    suspend fun saveSimkl(id: String): SetupAnswer {
        val typed = id.trim()
        if (!typed.isPlain()) return SetupAnswer.WRONG_SHAPE
        val url = simklBase.newBuilder().addPathSegments("oauth/pin").addQueryParameter("client_id", typed)
            .addQueryParameter("app-name", APP_NAME).addQueryParameter("app-version", BuildConfig.VERSION_NAME).build()
        val answer = tried(Request.Builder().url(url)) { body ->
            runCatching { JSONObject(body).optString("result") == "OK" }.getOrDefault(false)
        }
        if (answer == SetupAnswer.SAVED) save(SIMKL_ID to typed)
        return answer
    }

    private fun save(vararg values: Pair<String, String?>) {
        file.edit { values.forEach { (name, value) -> putString(name, value?.let(secrets::seal)) } }
        saves.value += 1
    }

    private suspend fun tried(request: Request.Builder, good: (String) -> Boolean): SetupAnswer = try {
        val call = client.newCall(request.header("User-Agent", "Curtain/${BuildConfig.VERSION_NAME}").header("Accept", "application/json").build())
        runInterruptible(Dispatchers.IO) {
            call.execute().use { response ->
                when {
                    response.isSuccessful -> if (good(response.body.string())) SetupAnswer.SAVED else SetupAnswer.REFUSED
                    response.code == 429 || response.code >= 500 -> SetupAnswer.UNREACHABLE
                    else -> SetupAnswer.REFUSED
                }
            }
        }
    } catch (_: IOException) {
        SetupAnswer.UNREACHABLE
    }

    // They go into headers and addresses, and both services use letters and digits only.
    private fun String.isPlain() = length in 16..128 && all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }

    companion object {
        /** The name Simkl shows next to what this app sends. */
        const val APP_NAME = "curtain"
        private const val TRAKT_ID = "trakt_id"
        private const val TRAKT_SECRET = "trakt_secret"
        private const val SIMKL_ID = "simkl_id"
    }
}
