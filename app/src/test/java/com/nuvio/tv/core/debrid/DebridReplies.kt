package com.nuvio.tv.core.debrid

import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamClientResolve
import com.squareup.moshi.Moshi
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.rules.ExternalResource
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/** Answers of the services as sample texts, served over a real connection: "GET /path" to the answer. */
class DebridReplies : ExternalResource() {
    val server = MockWebServer()
    val asked = mutableListOf<RecordedRequest>()
    private val answers = LinkedHashMap<String, ArrayDeque<MockResponse>>()

    val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            // The real addresses, one of them written into the calls themselves, are all led to the pretend service.
            val own = server.url("/")
            val url = chain.request().url.newBuilder().scheme(own.scheme).host(own.host).port(own.port).build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }.build()

    override fun before() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request }
                val key = "${request.method} ${request.requestUrl!!.encodedPath}"
                val queue = answers[key] ?: return MockResponse().setResponseCode(404)
                return if (queue.size > 1) queue.removeFirst() else queue.first()
            }
        }
        server.start()
    }

    override fun after() = server.shutdown()

    fun on(call: String, vararg replies: MockResponse) {
        answers[call] = ArrayDeque(replies.toList())
    }

    fun on(call: String, vararg bodies: String) = on(call, *bodies.map { MockResponse().setBody(it) }.toTypedArray())

    fun calls(): List<String> = synchronized(asked) { asked.map { "${it.method} ${it.requestUrl!!.encodedPath}" } }

    fun <T> api(base: String, type: Class<T>): T = Retrofit.Builder()
        .baseUrl(base.toHttpUrl())
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
        .build()
        .create(type)
}

internal fun reply(code: Int, body: String = "{}"): MockResponse = MockResponse().setResponseCode(code).setBody(body)

internal fun debridStore(settings: DebridSettings): DebridSettingsDataStore =
    mockk { every { this@mockk.settings } returns flowOf(settings.copy(enabled = true)) }

internal fun debridStream(service: String, hash: String = "abc", filename: String? = null, season: Int? = null, episode: Int? = null) = Stream(
    name = "Film",
    title = "Film",
    description = null,
    url = null,
    ytId = null,
    infoHash = null,
    fileIdx = null,
    externalUrl = null,
    behaviorHints = null,
    addonName = "Addon",
    addonLogo = null,
    clientResolve = StreamClientResolve(
        type = "torrent", infoHash = hash, fileIdx = null, magnetUri = "magnet:?xt=urn:btih:$hash", sources = null,
        torrentName = null, filename = filename, mediaType = null, mediaId = null, mediaOnlyId = null, title = "Film",
        season = season, episode = episode, service = service, serviceIndex = null, serviceExtension = null,
        isCached = true, stream = null
    )
)
