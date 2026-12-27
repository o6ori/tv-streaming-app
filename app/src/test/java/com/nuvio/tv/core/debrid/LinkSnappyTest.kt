package com.nuvio.tv.core.debrid

import com.nuvio.tv.data.remote.api.LinkSnappyApi
import com.nuvio.tv.domain.model.DebridSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class LinkSnappyTest {
    @get:Rule
    val replies = DebridReplies()

    private val api by lazy { replies.api("https://linksnappy.com/api/", LinkSnappyApi::class.java) }

    private fun resolve() = runBlocking {
        LinkSnappyDirectDebridResolver(debridStore(DebridSettings(linkSnappyCookie = "Auth=abc")), api, replies.client)
            .resolve(debridStream("linksnappy"), null, null)
    }

    @Test
    fun `signing in gives back the cookie and nothing of the password`() = runBlocking {
        replies.on("GET /api/AUTHENTICATE", reply(200, """{"status":"OK","error":false}""").addHeader("Set-Cookie", "Auth=abc; path=/; secure").addHeader("Set-Cookie", "user=wil; path=/"))
        val cookie = LinkSnappySignIn(api).signIn(" name ", "pass word")
        assertEquals("Auth=abc; user=wil", cookie)
        assertFalse(cookie!!.contains("pass"))
    }

    @Test
    fun `a wrong password gives nothing to keep`() = runBlocking {
        replies.on("GET /api/AUTHENTICATE", reply(200, """{"status":"ERROR","error":"Incorrect username or password"}""").addHeader("Set-Cookie", "s=1"))
        assertNull(LinkSnappySignIn(api).signIn("name", "bad"))
    }

    @Test
    fun `the service is only ever spoken to over https and stays hidden for now`() {
        val module = File("src/main/java/com/nuvio/tv/core/di/NetworkModule.kt").readText()
        assertTrue(module.contains("\"https://linksnappy.com/api/\""))
        assertFalse(DebridProviders.isVisible(DebridProviders.LINKSNAPPY_ID))
        assertTrue(DebridProviders.configuredServices(DebridSettings(linkSnappyCookie = "Auth=abc")).isEmpty())
    }

    @Test
    fun `an expired cookie asks for a new sign-in, a full quota does not`() {
        replies.on("GET /api/torrents/HASHCHECK", """{"status":"ERROR","error":"Please log in first"}""")
        assertEquals(DirectDebridResolveResult.AccountRefused, resolve())
        replies.on("GET /api/torrents/HASHCHECK", """{"status":"ERROR","error":"Daily quota exceeded"}""")
        assertEquals(DirectDebridResolveResult.Busy(429), resolve())
    }

    @Test
    fun `a title it does not have is not added`() {
        replies.on("GET /api/torrents/HASHCHECK", """{"status":"OK","error":false,"return":"NOTCACHED"}""")
        assertEquals(DirectDebridResolveResult.NotCached, resolve())
        assertEquals(1, replies.calls().size)
    }
}
