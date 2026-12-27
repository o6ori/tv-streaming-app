package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.core.tracking.TrackingEpisode
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingHistoryItem
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.data.repository.SimklIdResolver
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AniListScrobbleTest {
    private val service = MockWebServer().apply { start() }
    private val token = "secret-token-" + "x".repeat(60)
    private val waits = mutableListOf<Long>()
    private val kept = mutableMapOf<Int, String?>()
    private val profile = MutableStateFlow(1)
    private var toldEnded = 0
    private val simkl = mockk<SimklIdResolver>()
    private val auth = AniListAuth(
        AniListApi(OkHttpClient(), service.url("/")) { waits += it },
        object : AniListKept {
            override fun read(profileId: Int) = kept[profileId]
            override fun write(profileId: Int, value: String?) { kept[profileId] = value }
            override var whenCleared: () -> Unit = {}
        },
        profile, { toldEnded++ }, CoroutineScope(Dispatchers.Unconfined)
    )
    private val list = AniListList(auth, AniListIds({ true }, simkl))
    private val scrobbler = AniListScrobbler(auth, list)

    @After fun stop() = service.shutdown()

    private fun answer(body: String, code: Int = 200) = service.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun title(id: Int = 7, episodes: Int? = 12, listed: String? = null) =
        answer("""{"data":{"Media":{"id":$id,"episodes":$episodes,"mediaListEntry":$listed}}}""")
    private fun saved() = answer("""{"data":{"SaveMediaListEntry":{"id":1}}}""")
    private fun sent(): JSONObject = JSONObject(service.takeRequest().body.readUtf8()).getJSONObject("variables")
    private suspend fun signIn() {
        answer("""{"data":{"Viewer":{"id":1,"name":"viewer"}}}""")
        assertEquals(SetupAnswer.SAVED, auth.signIn(" $token\n"))
        service.takeRequest()
    }
    private fun media(episode: Int?, season: Int? = 1, ids: TrackingExternalIds = TrackingExternalIds(anilist = 7), kind: TrackingMediaKind = TrackingMediaKind.ANIME) =
        TrackingMediaReference(kind, "Title", ids = ids, episode = episode?.let { TrackingEpisode(season, it) })
    private suspend fun end(media: TrackingMediaReference, percent: Double = 95.0) =
        scrobbler.scrobble(TrackingScrobbleAction.STOP, TrackingScrobbleEvent(media, percent))

    @Test
    fun `progress never goes down, the last episode completes, a rewatch resets nothing`() {
        fun listed(status: String, progress: Int, repeat: Int = 0) = AniListListed(status, progress, repeat)
        assertEquals(AniListChange(1, "CURRENT"), aniListChange(null, 1, 12))
        assertEquals(AniListChange(5, "CURRENT"), aniListChange(listed("CURRENT", 4), 5, 12))
        assertEquals(AniListChange(1, "CURRENT"), aniListChange(listed("PLANNING", 0), 1, null))
        assertNull(aniListChange(listed("CURRENT", 8), 5, 12))
        assertNull(aniListChange(listed("CURRENT", 5), 5, 12))
        assertEquals(AniListChange(12, "COMPLETED"), aniListChange(listed("CURRENT", 11), 12, 12))
        assertEquals(AniListChange(1, "COMPLETED"), aniListChange(null, 1, 1))
        assertNull(aniListChange(listed("COMPLETED", 12), 1, 12))
        assertEquals(AniListChange(2, "REPEATING"), aniListChange(listed("REPEATING", 1), 2, 12))
        assertEquals(AniListChange(12, "COMPLETED", repeat = 2), aniListChange(listed("REPEATING", 11, 1), 12, 12))
        // A number the entry does not have belongs to another season.
        assertNull(aniListChange(null, 13, 12))
        assertNull(aniListChange(null, 0, 12))
    }

    @Test
    fun `only the end of an episode is sent, and nothing without an account`() = runBlocking {
        end(media(1))
        signIn()
        TrackingScrobbleAction.entries.forEach { scrobbler.scrobble(it, TrackingScrobbleEvent(media(1), 40.0)) }
        scrobbler.scrobble(TrackingScrobbleAction.PAUSE, TrackingScrobbleEvent(media(1), 95.0))
        assertEquals(1, service.requestCount)
        title(); saved()
        end(media(1))
        service.takeRequest()
        sent().let {
            assertEquals(7, it.getInt("mediaId")); assertEquals(1, it.getInt("progress")); assertEquals("CURRENT", it.getString("status"))
            assertFalse(it.has("repeat"))
        }
    }

    @Test
    fun `a title that is not anime sends nothing to AniList`() = runBlocking {
        signIn()
        coEvery { simkl.resolveIds("imdb", "tt1", any()) } returns SimklIdResolver.ResolvedIds(1, "tv")
        end(media(1, ids = TrackingExternalIds(imdb = "tt1"), kind = TrackingMediaKind.SHOW))
        AniListIds({ false }, simkl).entryOf(media(1, ids = TrackingExternalIds(imdb = "tt2"), kind = TrackingMediaKind.SHOW)).let(::assertNull)
        assertEquals(1, service.requestCount)
    }

    @Test
    fun `a season that is a title of its own gets its own number`() = runBlocking {
        signIn()
        coEvery { simkl.resolveIds("imdb", "tt1", any()) } returns SimklIdResolver.ResolvedIds(
            1, "anime", anilist = "7", sameShow = listOf(SimklIdResolver.SameShowEntry(2, "8")), tvdbSeasons = setOf(1)
        )
        coEvery { simkl.getEpisodeMapping(1, any()) } returns (1..12).map { SimklIdResolver.EpisodeMapping(it, 1, it) }
        // The second half of season 2 on TheTVDB, counted from 1 on AniList.
        coEvery { simkl.getEpisodeMapping(2, any()) } returns (1..12).map { SimklIdResolver.EpisodeMapping(it, 2, it + 12) }
        val ids = TrackingExternalIds(imdb = "tt1")
        title(id = 8); saved()
        end(media(15, 2, ids, TrackingMediaKind.SHOW))
        assertEquals(8, sent().getInt("id"))
        assertEquals(3, sent().getInt("progress"))
        // An episode no entry has is left alone.
        end(media(40, 2, ids, TrackingMediaKind.SHOW))
        end(media(1, 0, ids, TrackingMediaKind.SHOW))
        assertEquals(3, service.requestCount)
    }

    @Test
    fun `a season marked by hand is one change, and a film is one episode`() = runBlocking {
        signIn()
        title(episodes = 24, listed = """{"status":"CURRENT","progress":2,"repeat":0}"""); saved()
        AniListHistoryWriter(auth, list).addToHistory(1, (1..12).map { TrackingHistoryItem(media(it)) })
        service.takeRequest()
        assertEquals(12, sent().getInt("progress"))
        coEvery { simkl.resolveIds("imdb", "tt9", any()) } returns SimklIdResolver.ResolvedIds(9, "anime", anilist = "90", animeType = "movie")
        title(id = 90, episodes = 1); saved()
        end(media(null, ids = TrackingExternalIds(imdb = "tt9"), kind = TrackingMediaKind.MOVIE))
        service.takeRequest()
        assertEquals("COMPLETED", sent().getString("status"))
        assertEquals(5, service.requestCount)
    }

    @Test
    fun `an ended sign-in asks once for a new one and sends nothing more`() = runBlocking {
        signIn()
        answer("""{"errors":[{"message":"Invalid token","status":400}],"data":null}""", 400)
        assertTrue(runCatching { end(media(1)) }.exceptionOrNull() is AniListSignInEnded)
        assertTrue(auth.state.value.ended)
        assertFalse(auth.state.value.isSignedIn)
        end(media(2)); end(media(3))
        assertEquals(2, service.requestCount)
        assertEquals(1, toldEnded)
        // Another profile has its own account.
        profile.value = 2
        assertFalse(auth.state.value.ended)
        profile.value = 1
        assertTrue(auth.state.value.ended)
        signIn()
        assertFalse(auth.state.value.ended)
    }

    @Test
    fun `too many requests waits as told and then goes on`() = runBlocking {
        signIn()
        service.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "37").setBody("{}"))
        title(); saved()
        end(media(4))
        assertEquals(listOf(37_000L), waits)
        assertEquals(4, service.requestCount)
    }

    @Test
    fun `the token is in no log, no message and no text of the account`() = runBlocking {
        signIn()
        answer("no json", 500)
        val problem = runCatching { end(media(1)) }.exceptionOrNull()!!
        assertFalse(token in problem.toString())
        assertFalse(token in auth.state.value.toString())
        ShadowLog.getLogs().forEach { assertFalse(token in "${it.msg}${it.throwable}") }
        assertEquals(SetupAnswer.WRONG_SHAPE, auth.signIn("too short"))
        auth.signOut()
        assertNull(kept[1])
    }

    @Test
    fun `a score reaches an anime title and nothing else`() = runBlocking {
        signIn()
        val ratings = AniListRatings(auth, list)
        title(listed = """{"status":"CURRENT","progress":2,"repeat":0}"""); saved()
        assertTrue(ratings.rate(1, media(null), 8).isComplete)
        service.takeRequest()
        sent().let { assertEquals(80, it.getInt("score")); assertFalse(it.has("status")) }
        assertFalse(ratings.supports(media(1)))
        coEvery { simkl.resolveIds("imdb", "tt1", any()) } returns SimklIdResolver.ResolvedIds(1, "movie")
        assertEquals(0, ratings.rate(1, media(null, ids = TrackingExternalIds(imdb = "tt1"), kind = TrackingMediaKind.MOVIE), 8).attemptedCount)
        assertEquals(3, service.requestCount)
        coVerify(exactly = 1) { simkl.resolveIds(any(), any(), any()) }
    }
}
