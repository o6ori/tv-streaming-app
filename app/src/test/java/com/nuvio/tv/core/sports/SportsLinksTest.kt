package com.nuvio.tv.core.sports

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.backup.BackupCatalog
import com.nuvio.tv.core.backup.BackupPart
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SportsLinksTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val asked = CopyOnWriteArrayList<String>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path!!
                return when (request.path) {
                    "/k3y/manifest.json" -> json(
                        """{"id":"a","name":"Games","version":"1","types":["movie","tv","events"],"resources":["catalog","stream"],
                        "catalogs":[{"type":"movie","id":"films","name":"Films"},{"type":"tv","id":"all","name":"Always on"},
                        {"type":"events","id":"now","name":"Games"},{"type":"tv","id":"find","name":"Find","extra":[{"name":"search","isRequired":true}]}]}"""
                    )
                    "/films/manifest.json" -> json(
                        """{"id":"b","name":"Films","version":"1","types":["movie"],"resources":["catalog"],"catalogs":[{"type":"movie","id":"x","name":"X"}]}"""
                    )
                    "/k3y/catalog/tv/all.json" -> json("""{"metas":[{"id":"ch:1","type":"tv","name":"Channel One","poster":"https://p/1.png"},{"id":"ch:1","name":"Again"},{"name":"no id"}]}""")
                    "/k3y/catalog/events/now.json" -> json(
                        """{"metas":[{"id":"ev/1","type":"events","name":"A v B","released":"2026-12-26T18:00:00.000Z"},{"id":"ev2","name":"C v D"}]}"""
                    )
                    "/k3y/stream/events/ev%2F1.json" -> json(
                        """{"streams":[{"name":"HD","title":"First","url":"https://v/1.m3u8","behaviorHints":{"proxyHeaders":{"request":{"Referer":"https://r"}}}},
                        {"name":"torrent","infoHash":"abc"},{"name":"page","externalUrl":"https://page"},{"name":"SD","url":"https://v/2.m3u8"}]}"""
                    )
                    "/list?key=k3y" -> MockResponse().setBody("#EXTM3U\n#EXTINF:-1 group-title=\"G\",One\nhttps://v/a\n#EXTINF:-1 group-title=\"G\",one\nhttps://v/b\n#EXTINF:-1,Two\nhttps://v/c")
                    "/empty" -> MockResponse().setBody("#EXTM3U")
                    "/one.m3u8", "/plain" -> MockResponse().setBody("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts")
                    "/video" -> MockResponse().setHeader("Content-Type", "video/mp2t").setBody("G@@@")
                    "/page" -> MockResponse().setHeader("Content-Type", "text/html").setBody("<html></html>")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        start()
    }

    private fun json(text: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(text)
    private fun at(path: String) = server.url(path).toString()
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val reader = SportsReader(OkHttpClient(), moshi)
    private fun links() = SportsLinks(context, reader, SecretBox { secret })
    private val links = links()

    @After fun stop() = server.shutdown()

    @Test
    fun `an addon with channels or games is kept, and only there`() = runBlocking {
        assertEquals(SetupAnswer.SAVED, links.add(at("/k3y/manifest.json")))
        assertEquals(listOf(SportsLink.Addon(at("/k3y"), "Games")), links.all.value)
        assertEquals(SetupAnswer.NOT_SPORTS, links.add(at("/films/manifest.json")))
        assertEquals("its plain address works too, and once is enough", SetupAnswer.SAVED, links.add(at("/k3y")))
        assertEquals(1, links.all.value.size)
    }

    @Test
    fun `a list, a stream and a video are told apart`() = runBlocking {
        listOf("/list?key=k3y", "/plain", "/video").forEach { assertEquals(it, SetupAnswer.SAVED, links.add(at(it))) }
        val host = server.hostName
        assertEquals(
            listOf(SportsLink.Playlist(at("/list?key=k3y"), host), SportsLink.Direct(at("/plain"), host), SportsLink.Direct(at("/video"), host)),
            links.all.value
        )
    }

    @Test
    fun `what is no sports link says why`() = runBlocking {
        assertEquals(SetupAnswer.NOT_A_LINK, links.add("hello"))
        assertEquals(SetupAnswer.TORRENT, links.add("magnet:?xt=urn:btih:abc"))
        assertEquals(SetupAnswer.NOT_SPORTS, links.add(at("/page")))
        assertEquals(SetupAnswer.NOT_SPORTS, links.add(at("/empty")))
        assertEquals(SetupAnswer.UNREACHABLE, links.add(at("/gone")))
        assertTrue(links.all.value.isEmpty())
    }

    @Test
    fun `addresses are sealed, stay out of the log, come back after a restart and can be taken away`() = runBlocking {
        links.add(at("/list?key=k3y"))
        links.add(at("/k3y/manifest.json"))
        reader.read(links.all.value.first())
        val kept = context.getSharedPreferences("sports_links", 0).all.values
        assertTrue(kept.isNotEmpty())
        assertFalse(kept.any { "k3y" in it.toString() })
        assertFalse(ShadowLog.getLogs().any { "k3y" in it.msg.orEmpty() })
        assertFalse("k3y" in links.all.value.toString())

        val again = links()
        again.load()
        assertEquals(links.all.value, again.all.value)
        again.remove(again.all.value.first())
        assertEquals(listOf("Games"), again.all.value.map { it.name })
        val third = links().apply { load() }
        assertEquals(1, third.all.value.size)
    }

    @Test
    fun `a backup treats them as secrets`() {
        val store = BackupCatalog.stores.single { it.name == "sports_links" }
        assertEquals(BackupPart.SECRETS, store.part)
    }

    @Test
    fun `reads an addon's channels and games and leaves its films alone`() = runBlocking {
        val read = reader.read(SportsLink.Addon(at("/k3y"), "Games")) as SportsAnswer.Found
        assertEquals(listOf("Channel One", "A v B", "C v D"), read.events.map { it.title })
        assertEquals(listOf("Always on", "Games", "Games"), read.events.map { it.group })
        assertEquals(java.time.Instant.parse("2026-12-26T18:00:00Z").toEpochMilli(), read.events[1].startsAt)
        assertEquals("https://p/1.png", read.events[0].artwork)
        assertEquals(3, read.events.map { it.id }.toSet().size)
        assertFalse(asked.any { "films" in it || "find" in it })
    }

    @Test
    fun `an addon's links are asked for when a game is opened, playable ones only`() = runBlocking {
        val addon = SportsLink.Addon(at("/k3y"), "Games")
        val game = (reader.read(addon) as SportsAnswer.Found).events[1]
        val request = reader.open(game)
        assertEquals("A v B", request?.title)
        assertEquals(listOf("https://v/1.m3u8", "https://v/2.m3u8"), request?.links?.map { it.url })
        assertEquals(mapOf("Referer" to "https://r"), request?.links?.first()?.headers)
    }

    @Test
    fun `a channel listed twice has the second address in reserve`() = runBlocking {
        val read = reader.read(SportsLink.Playlist(at("/list?key=k3y"), "list")) as SportsAnswer.Found
        assertEquals(listOf("One", "Two"), read.events.map { it.title })
        assertEquals(listOf("https://v/a", "https://v/b"), reader.open(read.events.first())?.links?.map { it.url })
    }

    @Test
    fun `a link that is down says so instead of throwing`() = runBlocking {
        assertEquals(SportsAnswer.Unreachable, reader.read(SportsLink.Playlist(at("/gone"), "x")))
        assertEquals(SportsAnswer.Unreachable, reader.read(SportsLink.Addon("http://127.0.0.1:1", "x")))
        assertEquals(SportsAnswer.Nothing, reader.read(SportsLink.Playlist(at("/page"), "x")))
        assertEquals(null, reader.open(SportsEvent("x", "t", null, null, null, SportsLink.Addon(at("/gone"), "x"), "id", "tv")))
    }
}
