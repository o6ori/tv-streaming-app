package com.nuvio.tv.core.warnings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ContentWarningsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val asked = CopyOnWriteArrayList<String>()
    private var limit: MockResponse? = null
    private var time = 1_800_000_000_000L
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path!!
                limit?.let { return it }
                if (request.getHeader("X-API-KEY") != "good") return MockResponse().setResponseCode(401)
                return when (request.path) {
                    "/api/v3/itemtypes" -> MockResponse().setBody("[]")
                    "/api/v3/items?imdb=tt0050798" -> MockResponse().setBody("""[{"id":10752,"name":"Old Yeller","imdbId":"tt0050798"}]""")
                    "/api/v3/items/10752" -> MockResponse().setBody(OLD_YELLER)
                    else -> MockResponse().setBody("[]")
                }
            }
        }
        start()
    }
    private fun warnings() = ContentWarnings(context, OkHttpClient(), server.url("/api/v3/"), SecretBox { secret }, { time })
    private val warnings = warnings()

    @After fun stop() = server.shutdown()

    @Test
    fun `a topic counts only when more said yes than no, what most agree on first`() = runBlocking {
        warnings.saveKey("good")
        assertEquals(
            ContentWarningsAnswer.Known(listOf(ContentWarning("a dog dies", 57, 3), ContentWarning("a parent dies", 9, 8))),
            warnings.of("tt0050798")
        )
    }

    @Test
    fun `a title is asked for once a month, also after a restart and also when nobody knows it`() = runBlocking {
        warnings.saveKey("good")
        asked.clear()
        val first = warnings.of("tt0050798")
        assertEquals(ContentWarningsAnswer.Known(emptyList()), warnings.of("tt9"))
        assertEquals(3, asked.size)
        time += 29L * 24 * 60 * 60 * 1000
        assertEquals(first, warnings().of("tt0050798"))
        warnings().of("tt9")
        assertEquals(3, asked.size)
        time += 2L * 24 * 60 * 60 * 1000
        warnings.of("tt0050798")
        assertEquals(5, asked.size)
    }

    @Test
    fun `once the requests are used up it asks no more until the service says so, and keeps nothing`() = runBlocking {
        warnings.saveKey("good")
        asked.clear()
        limit = MockResponse().setResponseCode(429).setHeader("Retry-After", "120")
        assertEquals(ContentWarningsAnswer.TooMany, warnings.of("tt0050798"))
        limit = null
        assertEquals(ContentWarningsAnswer.TooMany, warnings.of("tt0050798"))
        assertEquals(1, asked.size)
        time += 121_000
        assertTrue((warnings.of("tt0050798") as ContentWarningsAnswer.Known).warnings.isNotEmpty())
    }

    @Test
    fun `only a key that works is kept, sealed, and no key asks nothing`() = runBlocking {
        assertFalse(warnings.has())
        assertEquals(ContentWarningsAnswer.KeyRefused, warnings.of("tt0050798"))
        assertTrue(asked.isEmpty())
        assertEquals(SetupAnswer.REFUSED, warnings.saveKey("bad"))
        assertEquals(SetupAnswer.WRONG_SHAPE, warnings.saveKey("gööd"))
        assertFalse(warnings.has())
        assertEquals(SetupAnswer.SAVED, warnings.saveKey(" good\n"))
        assertTrue(warnings.hasKey.value)
        assertFalse(context.getSharedPreferences("dogdie_key", 0).all.values.any { "good" in it.toString() })
        assertEquals(SetupAnswer.SAVED, warnings.saveKey(""))
        assertFalse(warnings.has())
    }

    @Test
    fun `an answer that is not what was promised is no crash`() = runBlocking {
        warnings.saveKey("good")
        limit = MockResponse().setBody("<html>down</html>")
        assertEquals(ContentWarningsAnswer.Unreachable, warnings.of("tt0050798"))
        limit = MockResponse().setResponseCode(503)
        assertEquals(ContentWarningsAnswer.Unreachable, warnings.of("tt0050798"))
    }

    private companion object {
        const val OLD_YELLER = """{"id":10752,"name":"Old Yeller","imdbId":"tt0050798","topicItemStats":[
            {"topicId":1,"topicName":"a parent dies","yesSum":9,"noSum":8},
            {"topicId":2,"topicName":"a cat dies","yesSum":4,"noSum":4},
            {"topicId":3,"topicName":"there are clowns","yesSum":0,"noSum":12},
            {"topicId":153,"topicName":"a dog dies","yesSum":57,"noSum":3}]}"""
    }
}
