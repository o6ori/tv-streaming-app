package com.nuvio.tv.core.tracking

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.data.simkl.SimklApiConfiguration
import com.nuvio.tv.data.simkl.buildSimklApiUrl
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class TrackerAppsTest {
    private val service = MockWebServer()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val id = "a1".repeat(32)
    private val secret = "b2".repeat(32)

    @Before fun start() = service.start()
    @After fun stop() = service.shutdown()

    private fun apps() = TrackerApps(context, OkHttpClient(), service.url("/trakt/"), service.url("/simkl/"), SecretBox { key })

    @Test
    fun `without ids both services are off, and pasting them switches them on without a restart`() = runBlocking<Unit> {
        val apps = apps()
        assertNull(apps.trakt())
        val simkl = SimklApiConfiguration(apps::simklId, TrackerApps.APP_NAME, "1.0")
        assertEquals("", simkl.clientId)

        service.enqueue(MockResponse().setBody("[]"))
        assertEquals(SetupAnswer.SAVED, apps.saveTrakt(" $id\n"))
        service.takeRequest().run {
            assertEquals("/trakt/genres/movies", path)
            assertEquals(id, getHeader("trakt-api-key"))
        }
        assertEquals(TraktApp(id, null), apps.trakt())
        assertEquals(1, apps.changes.value)

        service.enqueue(MockResponse().setBody("""{"result":"OK","user_code":"AB12C"}"""))
        assertEquals(SetupAnswer.SAVED, apps.saveSimkl(id))
        assertTrue("app-name=curtain" in service.takeRequest().path!!)
        assertEquals(id, simkl.clientId)
        assertTrue("client_id=$id" in buildSimklApiUrl(simkl, "/sync/activities"))
        // Kept for the next start, and not in plain sight.
        assertEquals(TraktApp(id, null), apps().trakt())
        val saved = context.getSharedPreferences("tracker_apps", Context.MODE_PRIVATE).all.values
        assertEquals(2, saved.size)
        saved.forEach { assertTrue(SecretBox.isSealed(it as String)) }
    }

    // Up to 1.0 the phone page asked for a secret too, and an app registered back then may still need it.
    @Test
    fun `a secret saved before is still used, until an id is pasted again`() = runBlocking<Unit> {
        val box = SecretBox { key }
        context.getSharedPreferences("tracker_apps", Context.MODE_PRIVATE).edit()
            .putString("trakt_id", box.seal(id)).putString("trakt_secret", box.seal(secret)).commit()
        assertEquals(TraktApp(id, secret), apps().trakt())

        service.enqueue(MockResponse().setBody("[]"))
        val other = "c3".repeat(32)
        assertEquals(SetupAnswer.SAVED, apps().saveTrakt(other))
        assertEquals(TraktApp(other, null), apps().trakt())
    }

    @Test
    fun `an id the service refuses, or cannot be asked about, is not kept`() = runBlocking<Unit> {
        val apps = apps()
        service.enqueue(MockResponse().setResponseCode(403))
        assertEquals(SetupAnswer.REFUSED, apps.saveTrakt(id))
        service.enqueue(MockResponse().setResponseCode(503))
        assertEquals(SetupAnswer.UNREACHABLE, apps.saveTrakt(id))
        service.enqueue(MockResponse().setResponseCode(412).setBody("""{"error":"client_id_failed"}"""))
        assertEquals(SetupAnswer.REFUSED, apps.saveSimkl(id))
        service.enqueue(MockResponse().setBody("""{"error":"client_id_failed"}"""))
        assertEquals(SetupAnswer.REFUSED, apps.saveSimkl(id))
        listOf("", "short", "$id é", "$id&x=1").forEach { assertEquals(it, SetupAnswer.WRONG_SHAPE, apps.saveSimkl(it)) }
        assertEquals(SetupAnswer.WRONG_SHAPE, apps.saveTrakt(""))
        assertEquals(4, service.requestCount)
        assertNull(apps.trakt())
        assertEquals("", apps.simklId())
    }
}
