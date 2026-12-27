package com.nuvio.tv.core.sports

import com.nuvio.tv.core.link.LinkProbe
import com.nuvio.tv.core.link.SourceLink
import com.nuvio.tv.core.link.addonBaseUrl
import com.nuvio.tv.core.link.linkTitle
import com.nuvio.tv.core.link.normalizeSourceLink
import com.nuvio.tv.core.link.videoLink
import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.data.remote.dto.AddonManifestDto
import com.nuvio.tv.data.remote.dto.CatalogResponseDto
import com.nuvio.tv.data.remote.dto.MetaPreviewDto
import com.nuvio.tv.data.remote.dto.StreamResponseDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

/** A game or a channel. [videoId] and [type] are how its addon knows it; a list's own entries carry their [links]. */
data class SportsEvent(
    val id: String,
    val title: String,
    /** Epoch milliseconds, or null for something that is always on. */
    val startsAt: Long?,
    val artwork: String?,
    val group: String?,
    val source: SportsLink,
    val videoId: String,
    val type: String,
    val links: List<LiveLink> = emptyList()
)

sealed interface SportsAnswer {
    /** [more] says that a list went on after the part that is shown. */
    data class Found(val events: List<SportsEvent>, val more: Boolean = false) : SportsAnswer
    data object Nothing : SportsAnswer
    data object Unreachable : SportsAnswer
}

/** Reads what a sports link offers. Its answers and addresses go into no cache and no log. */
@Singleton
class SportsReader @Inject constructor(client: OkHttpClient, private val moshi: Moshi) {
    private val client by lazy {
        client.newBuilder().cache(null).callTimeout(45, TimeUnit.SECONDS)
            .apply { interceptors().removeAll { it is HttpLoggingInterceptor } }.build()
    }

    sealed interface Identity {
        data class Found(val link: SportsLink) : Identity
        data object NotSports : Identity
        data object Unreachable : Identity
    }

    private class Refused : IOException()

    /** What a pasted address is: an addon, a list of channels or a single stream. */
    suspend fun identify(typed: String): Identity {
        val known = normalizeSourceLink(typed)
        val base = addonBaseUrl(typed) ?: return Identity.NotSports
        if (known !is SourceLink.Direct) return addonAt(base)
        val url = known.url
        val direct = Identity.Found(SportsLink.Direct(url, linkTitle(url)))
        val first = try {
            ask(url) { response ->
                when (val list = playlist(response, url)) {
                    is PlaylistResult.Channels -> Identity.Found(SportsLink.Playlist(url, linkTitle(url)))
                    PlaylistResult.OneStream -> direct
                    is PlaylistResult.Unreadable -> when {
                        list.problem == PlaylistProblem.NO_CHANNELS -> Identity.NotSports
                        videoLink(url) != null || LinkProbe.isVideoType(response.header("Content-Type")) -> direct
                        else -> null
                    }
                }
            }
        } catch (_: IOException) {
            Identity.Unreachable
        }
        if (first != null && first != Identity.Unreachable) return first
        val addon = addonAt(base)
        return if (first == Identity.Unreachable) addon else if (addon is Identity.Found) addon else Identity.NotSports
    }

    private suspend fun addonAt(base: String): Identity = try {
        val addon = manifest(base)
        if (addon == null || catalogs(addon).isEmpty()) Identity.NotSports
        else Identity.Found(SportsLink.Addon(base, addon.displayName))
    } catch (_: IOException) {
        Identity.Unreachable
    }

    suspend fun read(link: SportsLink): SportsAnswer = try {
        when (link) {
            is SportsLink.Addon -> addonEvents(link)
            is SportsLink.Playlist -> when (val list = ask(link.url) { playlist(it, link.url) }) {
                is PlaylistResult.Channels -> SportsAnswer.Found(channelEvents(link, list.channels), list.more)
                PlaylistResult.OneStream -> SportsAnswer.Found(listOf(streamEvent(link)))
                else -> SportsAnswer.Nothing
            }
            is SportsLink.Direct -> SportsAnswer.Found(listOf(streamEvent(link)))
        }
    } catch (_: IOException) {
        SportsAnswer.Unreachable
    }

    /** What plays [event], the best first, or null when nothing does right now. */
    suspend fun open(event: SportsEvent): LiveRequest? {
        val links = event.links.ifEmpty {
            try {
                val found = json(address(event.source.url, "stream", event.type, event.videoId), StreamResponseDto::class.java)
                found?.streams.orEmpty().map { it.toDomain(event.source.name, null) }.mapNotNull { stream ->
                    val url = stream.url?.takeIf(::isWebAddress) ?: return@mapNotNull null
                    LiveLink(url, stream.name ?: stream.title ?: event.source.name, stream.behaviorHints?.proxyHeaders?.request.orEmpty())
                }
            } catch (_: IOException) {
                emptyList()
            }
        }
        return if (links.isEmpty()) null else LiveRequest(event.title, links)
    }

    private suspend fun addonEvents(link: SportsLink.Addon): SportsAnswer = coroutineScope {
        val addon = manifest(link.url) ?: return@coroutineScope SportsAnswer.Nothing
        val asked = catalogs(addon)
        val answers = asked.map { catalog ->
            async {
                try {
                    json(address(link.url, "catalog", catalog.apiType, catalog.id), CatalogResponseDto::class.java)?.metas.orEmpty()
                        .mapNotNull { meta -> meta?.let { event(link, catalog, it) } }
                } catch (_: IOException) {
                    null
                }
            }
        }.awaitAll()
        val events = answers.filterNotNull().flatten().distinctBy { it.id }
        when {
            events.isNotEmpty() -> SportsAnswer.Found(events)
            asked.isNotEmpty() && answers.all { it == null } -> SportsAnswer.Unreachable
            else -> SportsAnswer.Nothing
        }
    }

    private fun event(link: SportsLink, catalog: CatalogDescriptor, meta: MetaPreviewDto): SportsEvent? {
        val id = meta.id?.takeIf { it.isNotBlank() } ?: return null
        val type = meta.type?.takeIf { it.isNotBlank() } ?: catalog.apiType
        return SportsEvent(
            id = "${link.url.hashCode()}|$type|$id",
            title = meta.name?.takeIf { it.isNotBlank() } ?: return null,
            startsAt = meta.released?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            artwork = listOf(meta.background.takeIf { meta.poster.isNullOrBlank() }, meta.poster, meta.logo).firstOrNull { !it.isNullOrBlank() },
            group = catalog.name.takeIf { it.isNotBlank() },
            source = link,
            videoId = id,
            type = type
        )
    }

    private fun channelEvents(link: SportsLink, channels: List<SportsChannel>): List<SportsEvent> =
        channels.groupBy { it.group to it.name.lowercase() }.values.mapIndexed { at, same ->
            val first = same.first()
            SportsEvent(
                id = "${link.url.hashCode()}|$at",
                title = first.name,
                startsAt = null,
                artwork = first.logo,
                group = first.group ?: link.name,
                source = link,
                videoId = first.url,
                type = CHANNEL,
                links = same.map { LiveLink(it.url, it.name, it.headers) }
            )
        }

    private fun streamEvent(link: SportsLink) = SportsEvent(
        id = link.url.hashCode().toString(), title = link.name, startsAt = null, artwork = null, group = null,
        source = link, videoId = link.url, type = CHANNEL, links = listOf(LiveLink(link.url, link.name))
    )

    private suspend fun manifest(base: String): Addon? {
        val query = base.indexOf('?')
        val address = if (query < 0) "$base/manifest.json" else base.take(query).trimEnd('/') + "/manifest.json" + base.drop(query)
        return json(address, AddonManifestDto::class.java)?.toDomain(base)
    }

    private fun catalogs(addon: Addon): List<CatalogDescriptor> = addon.catalogs.filter {
        it.apiType.lowercase() in TYPES && !it.isSearchOnlyCatalog() && !it.hasRequiredExtraWithoutDefault()
    }.take(MAX_CATALOGS)

    private suspend fun <T : Any> json(url: String, type: Class<T>): T? = ask(url) { response ->
        try {
            response.body?.source()?.let { moshi.adapter(type).fromJson(it) }
        } catch (_: JsonDataException) {
            null
        } catch (_: com.squareup.moshi.JsonEncodingException) {
            null
        }
    }

    private suspend fun <T> ask(url: String, read: (Response) -> T): T = runInterruptible(Dispatchers.IO) {
        val request = try {
            Request.Builder().url(url).build()
        } catch (_: IllegalArgumentException) {
            throw Refused()
        }
        client.newCall(request).execute().use { if (it.isSuccessful) read(it) else throw Refused() }
    }

    private fun playlist(response: Response, url: String): PlaylistResult {
        val source = response.body?.source() ?: return PlaylistResult.Unreadable(PlaylistProblem.EMPTY)
        // A stream has no lines and no end, so look at how it begins before reading it as text.
        source.request(START)
        val start = source.buffer.snapshot(minOf(source.buffer.size, START).toInt()).utf8()
        if (start.isNotBlank() && !start.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U", ignoreCase = true)) {
            return PlaylistResult.Unreadable(PlaylistProblem.NOT_A_LIST)
        }
        return source.inputStream().bufferedReader().useLines { readPlaylist(it, url) }
    }

    private fun address(base: String, resource: String, type: String, id: String): String {
        val query = base.indexOf('?')
        val path = "/$resource/${encoded(type)}/${encoded(id)}.json"
        return if (query < 0) base.trimEnd('/') + path else base.take(query).trimEnd('/') + path + base.drop(query)
    }

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private fun isWebAddress(url: String) = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    private companion object {
        const val START = 64L
        const val MAX_CATALOGS = 20
        const val CHANNEL = "tv"
        val TYPES = setOf("tv", "channel", "events", "event", "sports", "sport")
    }
}
