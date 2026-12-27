package com.nuvio.tv.core.debrid

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.remote.api.DeepbridApi
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamClientResolve
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/** Deepbrid cannot say beforehand whether it has a title, so it is added, and removed again when it is not ready. */
@Singleton
class DeepbridDirectDebridResolver @Inject constructor(
    private val dataStore: DebridSettingsDataStore,
    private val api: DeepbridApi
) {
    suspend fun resolve(
        stream: Stream,
        season: Int?,
        episode: Int?,
        mayAddToAccount: Boolean = true
    ): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Error
        val key = dataStore.settings.first().deepbridApiKey.trim()
        if (key.isBlank()) return DirectDebridResolveResult.MissingApiKey
        if (!mayAddToAccount) return DirectDebridResolveResult.NotCached
        val magnet = resolve.magnetUri?.takeIf { it.isNotBlank() }
            ?: (resolve.infoHash ?: stream.getEffectiveInfoHash())?.let { "magnet:?xt=urn:btih:$it" }
            ?: return DirectDebridResolveResult.Stale
        return try {
            addAndResolve("Bearer $key", magnet, resolve, season, episode)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            DirectDebridResolveResult.Error
        }
    }

    private suspend fun addAndResolve(
        authorization: String,
        magnet: String,
        resolve: StreamClientResolve,
        season: Int?,
        episode: Int?
    ): DirectDebridResolveResult {
        // Without this list the app cannot tell its own entry from one the viewer added, and then removes nothing.
        val before = api.listTorrents(authorization).let { answer ->
            val json = answer.json()
            json.refusal(answer)?.let { return it }
            json.torrents()?.mapNotNull { it.text("id") }?.toSet()
        }
        val answer = api.addMagnet(authorization, magnet)
        val json = answer.json()
        json.refusal(answer)?.let { return it }
        val id = json.torrentId() ?: return DirectDebridResolveResult.Stale
        var result: DirectDebridResolveResult = DirectDebridResolveResult.NotCached
        try {
            result = fromTorrent(authorization, id, resolve, season, episode)
        } finally {
            if (result !is DirectDebridResolveResult.Success && before != null && id !in before) {
                withContext(NonCancellable) {
                    runCatching {
                        val deleted = api.deleteTorrent(authorization, id)
                        deleted.body()?.close()
                        deleted.errorBody()?.close()
                    }
                }
            }
        }
        return result
    }

    private suspend fun fromTorrent(
        authorization: String,
        id: String,
        resolve: StreamClientResolve,
        season: Int?,
        episode: Int?
    ): DirectDebridResolveResult {
        val retry = NotReadyRetry()
        while (true) {
            val answer = api.torrent(authorization, id)
            val json = answer.json()
            json.refusal(answer)?.let { return it }
            val torrent = json.torrents()?.firstOrNull { it.text("id") == id }
                ?: json.obj()
                ?: return DirectDebridResolveResult.Stale
            val status = torrent.text("status")?.lowercase()
            if (status in GONE) return DirectDebridResolveResult.Stale
            val links = torrent.get("links")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull { it.takeIf { link -> link.isJsonPrimitive }?.asString?.let(BASE::resolve) }
                .orEmpty()
            if (links.isEmpty() || (status != null && status != "downloaded")) {
                if (retry.again()) continue
                return DirectDebridResolveResult.NotCached
            }
            val title = torrent.text("filename")
            val files = links.map { link ->
                val name = link.pathSegments.lastOrNull { it.isNotBlank() }.orEmpty()
                // A single file is often a short link without a name of its own.
                DeepbridFile(if (!name.hasDebridVideoExtension() && links.size == 1) title ?: name else name, link)
            }
            val single = files.singleOrNull()
            val file = single?.takeIf { !it.name.hasDebridVideoExtension() && !it.name.looksLikeArchive() }
                ?: selectDebridFile(
                    files = files,
                    resolve = resolve.copy(fileIdx = null),
                    season = season,
                    episode = episode,
                    path = { it.name },
                    isPlayable = { it.name.hasDebridVideoExtension() },
                    size = { 0L }
                )
                ?: return DirectDebridResolveResult.Stale
            return DirectDebridResolveResult.Success(url = file.link.toString(), filename = file.name, videoSize = null)
        }
    }

    private class DeepbridFile(val name: String, val link: okhttp3.HttpUrl)

    private fun String.looksLikeArchive() = endsWith(".rar", true) || endsWith(".zip", true)

    private fun JsonElement?.torrents(): List<JsonObject>? = when {
        this == null -> null
        isJsonArray -> asJsonArray.mapNotNull { it.obj() }
        isJsonObject -> asJsonObject.let { whole ->
            if (whole.text("id") != null) listOf(whole)
            else whole.entrySet().flatMap { (_, value) ->
                if (value.isJsonArray) value.asJsonArray.mapNotNull { it.obj() } else listOfNotNull(value.obj())
            }
        }
        else -> null
    }

    private fun JsonElement?.torrentId(): String? =
        obj()?.let { it.text("id") ?: it.text("torrent_id") } ?: torrents()?.firstNotNullOfOrNull { it.text("id") }

    private fun JsonElement?.refusal(answer: Response<ResponseBody>): DirectDebridResolveResult? {
        val error = obj()?.number("error") ?: 0L
        return when {
            answer.isSuccessful && error == 0L -> null
            answer.code() == 401 || answer.code() == 403 || error == 401L || error == 403L || error == NOT_PREMIUM ->
                DirectDebridResolveResult.AccountRefused
            else -> DirectDebridResolveResult.busyOrNull(answer.code())
                ?: DirectDebridResolveResult.busyOrStale(error.toInt())
        }
    }

    private companion object {
        const val NOT_PREMIUM = 2L
        val GONE = setOf("error", "dead", "magnet_error", "virus")
        val BASE = requireNotNull("https://www.deepbrid.com/".toHttpUrlOrNull())
    }
}
