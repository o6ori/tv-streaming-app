package com.nuvio.tv.core.debrid

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.remote.api.LinkSnappyApi
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Signs in once with name and password and hands back only the cookie; the password is kept nowhere. */
class LinkSnappySignIn @Inject constructor(private val api: LinkSnappyApi) {
    /** The cookie to keep, or null when LinkSnappy did not accept the name or the password. */
    suspend fun signIn(username: String, password: String): String? {
        val answer = api.signIn(username.trim(), password)
        val accepted = answer.json().obj()?.text("status").equals("OK", ignoreCase = true)
        if (!answer.isSuccessful || !accepted) return null
        return answer.headers().values("Set-Cookie")
            .map { it.substringBefore(';').trim() }
            .filter { '=' in it && !it.endsWith("=deleted") && !it.endsWith("=") }
            .distinctBy { it.substringBefore('=') }
            .joinToString("; ")
            .takeIf { it.isNotBlank() }
    }
}

@Singleton
class LinkSnappyDirectDebridResolver @Inject constructor(
    private val dataStore: DebridSettingsDataStore,
    private val api: LinkSnappyApi,
    @param:Named("directDebrid") private val http: OkHttpClient
) {
    suspend fun resolve(
        stream: Stream,
        season: Int?,
        episode: Int?,
        mayAddToAccount: Boolean = true
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val cookie = dataStore.settings.first().linkSnappyCookie.trim()
        if (cookie.isBlank()) return DirectDebridResolveResult.MissingApiKey
        if (!mayAddToAccount) return DirectDebridResolveResult.NotCached
        val hash = (resolve.infoHash ?: stream.getEffectiveInfoHash())?.trim()?.lowercase()
            ?: return DirectDebridResolveResult.Stale
        return try {
            val check = api.hashCheck(cookie, hash)
            val known = check.json()
            known.refusal(check)?.let { return it }
            if (!known.obj()?.text("return").equals("CACHED", ignoreCase = true)) return DirectDebridResolveResult.NotCached

            val add = api.addMagnet(cookie, resolve.magnetUri?.takeIf { it.isNotBlank() } ?: "magnet:?xt=urn:btih:$hash")
            val added = add.json()
            added.refusal(add)?.let { return it }
            val id = added.obj()?.get("return")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.firstOrNull().obj()?.text("torrentid")
                ?: return DirectDebridResolveResult.Stale

            val retry = NotReadyRetry()
            while (true) {
                val start = api.start(cookie, id)
                val started = start.json()
                val message = started.message()
                if (message != null && "in progress" in message && retry.again()) continue
                started.refusal(start)?.let { return it }
                break
            }
            var files = emptyList<LinkSnappyFile>()
            while (files.isEmpty()) {
                val answer = api.files(cookie, id)
                val json = answer.json()
                json.refusal(answer)?.let { return it }
                files = json.videoFiles()
                if (files.isEmpty() && !retry.again()) return DirectDebridResolveResult.Stale
            }
            val file = selectDebridFile(
                files = files,
                resolve = resolve.copy(fileIdx = null),
                season = season,
                episode = episode,
                path = { it.name },
                isPlayable = { true },
                size = { it.size ?: 0L }
            ) ?: return DirectDebridResolveResult.Stale
            val url = playableAddress(file.link, cookie) ?: return DirectDebridResolveResult.Stale
            DirectDebridResolveResult.Success(url = url, filename = file.name, videoSize = file.size)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            DirectDebridResolveResult.Error
        }
    }

    /** The link in the list only works with the cookie and leads on to the real address, which is what the player gets. */
    private suspend fun playableAddress(link: String, cookie: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(link).header("Cookie", cookie).header("Range", "bytes=0-0").build()
        http.newCall(request).execute().use { answer ->
            answer.request.url.toString().takeIf { answer.isSuccessful && answer.request.url.isHttps }
        }
    }

    private class LinkSnappyFile(val name: String, val size: Long?, val link: String)

    /** Files sit in a tree of folders; a file names itself as a video. */
    private fun JsonElement?.videoFiles(key: String = ""): List<LinkSnappyFile> {
        val node: JsonObject = obj() ?: return this?.takeIf { it.isJsonArray }?.asJsonArray?.flatMap { it.videoFiles() }.orEmpty()
        val link = node.text("downloadLink")
        if (link != null) {
            if (!node.text("isVideo").equals("y", ignoreCase = true)) return emptyList()
            return listOf(LinkSnappyFile(node.text("name") ?: node.text("filename") ?: key, node.number("size"), link))
        }
        return node.entrySet().flatMap { (name, value) -> value.videoFiles(name) }
    }

    private fun JsonElement?.message(): String? = obj()?.text("error")?.takeIf { it != "false" }?.lowercase()

    private fun JsonElement?.refusal(answer: Response<ResponseBody>): DirectDebridResolveResult? {
        val message = message()
        return when {
            answer.code() == 401 || answer.code() == 403 -> DirectDebridResolveResult.AccountRefused
            message != null && REFUSED_ACCOUNT.any { it in message } -> DirectDebridResolveResult.AccountRefused
            !answer.isSuccessful -> DirectDebridResolveResult.busyOrStale(answer.code())
            message != null && OVER_QUOTA.any { it in message } -> DirectDebridResolveResult.Busy(429)
            message != null -> DirectDebridResolveResult.Stale
            else -> null
        }
    }

    private companion object {
        val REFUSED_ACCOUNT = listOf("log in", "login", "logged", "not authenticated", "expired", "premium", "elite")
        val OVER_QUOTA = listOf("quota", "limit", "exceeded")
    }
}
