package com.nuvio.tv.core.debrid

import com.nuvio.tv.data.remote.api.RealDebridApi
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.domain.model.Stream
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RefusedSourcesTest {
    @get:Rule
    val replies = DebridReplies()

    private val base = "/rest/1.0"
    private val settings = DebridSettings(realDebridApiKey = "rd", torboxApiKey = "tb")

    private fun realDebrid(): RealDebridDirectDebridResolver {
        val api = replies.api("https://api.real-debrid.com$base/", RealDebridApi::class.java)
        val accounts = mockk<DebridAccounts>(relaxed = true) { coEvery { findReady(any(), any(), any()) } returns null }
        return RealDebridDirectDebridResolver(debridStore(settings), api, RealDebridFileSelector(), RealDebridAuth(mockk(), api), accounts)
    }

    @Test
    fun `a file Real-Debrid refuses is remembered and not asked for again`() = runBlocking {
        replies.on("POST $base/torrents/addMagnet", reply(403, """{"error":"infringing_file","error_code":35}"""))
        val resolver = realDebrid()
        assertEquals(DirectDebridResolveResult.FileRefused, resolver.resolve(debridStream("realdebrid"), null, null))
        assertEquals(DirectDebridResolveResult.FileRefused, resolver.resolve(debridStream("realdebrid", hash = "ABC"), null, null))
        assertEquals(1, replies.calls().count { it.endsWith("addMagnet") })
    }

    @Test
    fun `a file refused only at the last step is refused too, and taken out of the account`() = runBlocking {
        replies.on("POST $base/torrents/addMagnet", """{"id":"T1"}""")
        replies.on(
            "GET $base/torrents/info/T1",
            """{"id":"T1","status":"waiting_files_selection","files":[{"id":1,"path":"/Film.mkv","bytes":9,"selected":0}]}""",
            """{"id":"T1","status":"downloaded","files":[{"id":1,"path":"/Film.mkv","bytes":9,"selected":1}],"links":["https://real-debrid.com/d/1"]}"""
        )
        replies.on("POST $base/torrents/selectFiles/T1", reply(204, ""))
        replies.on("POST $base/unrestrict/link", reply(451, """{"error":"infringing_file","error_code":35}"""))
        replies.on("DELETE $base/torrents/delete/T1", reply(204, ""))
        assertEquals(DirectDebridResolveResult.FileRefused, realDebrid().resolve(debridStream("realdebrid"), null, null))
        assertTrue("DELETE $base/torrents/delete/T1" in replies.calls())
    }

    @Test
    fun `with two services and one expired, the other plays and one notice shows`() = runBlocking {
        replies.on("POST $base/torrents/addMagnet", reply(401, """{"error":"bad_token","error_code":8}"""))
        val torbox = mockk<TorboxDirectDebridResolver> {
            coEvery { resolve(any(), any(), any()) } returns DirectDebridResolveResult.Success("https://cdn/film.mkv", "film.mkv", 1L)
        }
        val told = mutableListOf<String>()
        val linkStore = mockk<ResolvedLinkStore>(relaxed = true)
        coEvery { linkStore.get(any()) } returns null
        val resolver = DirectDebridResolver(
            debridStore(settings), torbox, realDebrid(), mockk(), mockk(), mockk(), mockk(relaxed = true),
            mockk(relaxed = true), linkStore, mockk(relaxed = true), mockk(relaxed = true), RefusedAccounts(told::add), mockk(), mockk()
        )
        fun direct(service: String, hash: String) =
            debridStream(service, hash = hash).let { it.copy(clientResolve = it.clientResolve?.copy(type = "debrid")) }
        val first = direct("realdebrid", "one")
        val second = direct("realdebrid", "two")
        val other = direct("torbox", "three")

        assertTrue(resolver.accountWorksFor(first))
        assertEquals(DirectDebridResolveResult.AccountRefused, resolver.resolve(first, null, null))
        assertFalse(resolver.accountWorksFor(second))
        assertTrue(resolver.accountWorksFor(other))
        assertTrue(resolver.resolve(other, null, null) is DirectDebridResolveResult.Success)
        resolver.resolve(second, null, null)
        assertEquals(listOf(DebridProviders.REAL_DEBRID_ID), told)
    }

    @Test
    fun `a torrent without a service goes on to the account that works`() = runBlocking {
        replies.on("POST $base/torrents/addMagnet", reply(401, """{"error":"bad_token","error_code":8}"""))
        val both = DebridSettings(enabled = true, realDebridApiKey = "expired", allDebridApiKey = "works", preferredResolverProviderId = DebridProviders.REAL_DEBRID_ID)
        val allDebrid = mockk<AllDebridDirectDebridResolver> {
            coEvery { resolve(any(), any(), any(), any()) } returns DirectDebridResolveResult.Success("https://cdn/film.mkv", "film.mkv", 1L)
        }
        val told = mutableListOf<String>()
        val linkStore = mockk<ResolvedLinkStore>(relaxed = true)
        coEvery { linkStore.get(any()) } returns null
        val resolver = DirectDebridResolver(
            debridStore(both), mockk(), realDebrid(), allDebrid, mockk(), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), linkStore, mockk(relaxed = true), mockk(relaxed = true), RefusedAccounts(told::add), mockk(), mockk()
        )
        fun torrent(hash: String) = Stream("Film 1080p", null, null, null, null, hash, 0, null, null, "Test", null)
        val first = torrent("a".repeat(40))
        assertEquals(DirectDebridResolveResult.Success("https://cdn/film.mkv", "film.mkv", 1L), resolver.resolve(first, null, null))
        assertTrue(resolver.accountWorksFor(torrent("b".repeat(40))))
        assertTrue(resolver.resolve(torrent("b".repeat(40)), null, null) is DirectDebridResolveResult.Success)
        assertEquals("asked once", 1, replies.calls().count { it.endsWith("addMagnet") })
        assertEquals(listOf(DebridProviders.REAL_DEBRID_ID), told)
    }

    @Test
    fun `a new key is given a new chance`() {
        val accounts = RefusedAccounts {}
        accounts.refused("torbox", "old", tell = true)
        assertTrue(accounts.isRefused("torbox", "old"))
        assertFalse(accounts.isRefused("torbox", "new"))
    }
}
