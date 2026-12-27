package com.nuvio.tv.core.debrid

import com.nuvio.tv.data.remote.api.DeepbridApi
import com.nuvio.tv.domain.model.DebridSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DeepbridResolverTest {
    @get:Rule
    val replies = DebridReplies()

    private val base = "/api/v1/torrents"

    private fun resolve(season: Int? = null, episode: Int? = null) = runBlocking {
        DeepbridDirectDebridResolver(
            debridStore(DebridSettings(deepbridApiKey = "key")),
            replies.api("https://www.deepbrid.com/api/v1/", DeepbridApi::class.java)
        ).resolve(debridStream("deepbrid"), season, episode)
    }

    private fun account(list: String = "[]") {
        replies.on("GET $base/info", list)
        replies.on("POST $base/add", """{"error":0,"id":7}""")
        replies.on("DELETE $base/delete/7", """{"error":0,"deleted":1}""")
    }

    @Test
    fun `a ready title returns its link`() {
        replies.on("POST $base/add", """{"error":0,"id":7}""")
        replies.on("GET $base/info", """[]""", """{"id":7,"filename":"Film.2020.mkv","progress":100,"links":["https://www.deepbrid.com/d/xyz"],"status":"downloaded"}""")
        val result = resolve() as DirectDebridResolveResult.Success
        assertEquals("https://www.deepbrid.com/d/xyz", result.url)
        assertEquals("Film.2020.mkv", result.filename)
        assertEquals("Bearer key", replies.asked.first().getHeader("Authorization"))
        assertFalse("DELETE $base/delete/7" in replies.calls())
    }

    @Test
    fun `a season returns the wanted episode`() {
        replies.on("POST $base/add", """{"error":0,"id":7}""")
        replies.on("GET $base/info", """[]""", """{"id":7,"filename":"Show","links":["https://dl.deepbrid.com/a/Show.S01E01.mkv","https://dl.deepbrid.com/a/Show.S01E02.mkv"],"status":"downloaded"}""")
        assertTrue((resolve(1, 2) as DirectDebridResolveResult.Success).url.endsWith("S01E02.mkv"))
    }

    @Test
    fun `one still downloading is not ready, and is removed when the app added it`() {
        account()
        replies.on("GET $base/info", """[]""", """{"id":7,"progress":12,"links":[],"status":"downloading"}""")
        assertEquals(DirectDebridResolveResult.NotCached, resolve())
        assertTrue("DELETE $base/delete/7" in replies.calls())
    }

    @Test
    fun `one the viewer was already downloading stays`() {
        account()
        replies.on("GET $base/info", """[{"id":7,"status":"downloading"}]""", """{"id":7,"links":[],"status":"downloading"}""")
        assertEquals(DirectDebridResolveResult.NotCached, resolve())
        assertFalse("DELETE $base/delete/7" in replies.calls())
    }

    @Test
    fun `a bad key and a free account are the account's fault, a limit is not`() {
        replies.on("GET $base/info", reply(401, """{"error":401,"message":"Invalid key"}"""))
        assertEquals(DirectDebridResolveResult.AccountRefused, resolve())
        replies.on("GET $base/info", """{"error":2,"message":"Premium only"}""")
        assertEquals(DirectDebridResolveResult.AccountRefused, resolve())
        replies.on("GET $base/info", reply(429, """{"error":429}"""))
        assertEquals(DirectDebridResolveResult.Busy(429), resolve())
    }
}
