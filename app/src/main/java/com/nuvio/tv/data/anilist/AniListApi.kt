package com.nuvio.tv.data.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** [status] is AniList's own number. The message never holds the token or what was sent. */
class AniListException(val status: Int) : IOException("AniList answered $status")

/** The token is over, taken back or not a token. Only a new one from anilist.co helps. */
class AniListSignInEnded : IOException("AniList sign-in ended")

/** AniList's one address. It allows 30 requests a minute and says how long to wait when that is used up. */
@Singleton
class AniListApi internal constructor(
    private val client: OkHttpClient,
    private val url: HttpUrl,
    private val wait: suspend (Long) -> Unit
) {
    @Inject
    constructor(client: OkHttpClient) : this(client, "https://graphql.anilist.co/".toHttpUrl(), { delay(it) })

    /** The answer's "data". */
    suspend fun ask(token: String, query: String, variables: Map<String, Any> = emptyMap()): JSONObject {
        val body = JSONObject().put("query", query).put("variables", JSONObject(variables)).toString()
        repeat(MAX_WAITS) {
            val reply = send(token, body)
            if (reply.status != 429) return reply.data()
            wait(((reply.retryAfterS ?: DEFAULT_WAIT_S).coerceIn(1, MAX_WAIT_S)) * 1_000)
        }
        return send(token, body).data()
    }

    private class Reply(val status: Int, val retryAfterS: Long?, val body: String) {
        fun data(): JSONObject {
            val json = try {
                JSONObject(body)
            } catch (_: JSONException) {
                throw AniListException(status)
            }
            val errors = json.optJSONArray("errors")
            // A bad token comes back as a plain 400 with these words.
            val badToken = errors != null && (0 until errors.length()).any {
                errors.optJSONObject(it)?.optString("message").orEmpty().contains("invalid token", ignoreCase = true)
            }
            if (status == 401 || badToken) throw AniListSignInEnded()
            val code = errors?.optJSONObject(0)?.optInt("status")?.takeIf { it > 0 } ?: status
            if (status !in 200..299 || errors != null && errors.length() > 0) throw AniListException(code)
            return json.optJSONObject("data") ?: throw AniListException(status)
        }
    }

    private suspend fun send(token: String, body: String): Reply {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        return runInterruptible(Dispatchers.IO) {
            client.newCall(request).execute().use { Reply(it.code, it.header("Retry-After")?.trim()?.toLongOrNull(), it.body.string()) }
        }
    }

    private companion object {
        const val MAX_WAITS = 2
        const val DEFAULT_WAIT_S = 60L
        const val MAX_WAIT_S = 120L
    }
}
