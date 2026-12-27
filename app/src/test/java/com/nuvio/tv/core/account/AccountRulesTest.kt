package com.nuvio.tv.core.account

import com.nuvio.tv.domain.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRulesTest {
    private fun profile(id: Int, name: String, primaryAddons: Boolean = false) =
        UserProfile(id = id, name = name, avatarColorHex = "#111111", usesPrimaryAddons = primaryAddons)

    @Test
    fun `calls that would carry keys or source links are refused`() {
        listOf(
            "sync_push_addons", "sync_push_plugins", "sync_push_provider_credentials", "sync_seed_provider_credentials",
            "sync_push_media_servers", "set_profile_pin", "verify_profile_pin", "something_new"
        ).forEach { assertFalse(it, AccountTraffic.allows("/rest/v1/rpc/$it")) }
        assertFalse(AccountTraffic.allows("/rest/v1/addons"))
        assertFalse(AccountTraffic.allows("/rest/v1/plugins"))
        assertFalse(AccountTraffic.allows("/storage/v1/object/x"))
        assertFalse(AccountTraffic.allows("/rest/v1/rpc/sync_push_profiles/../sync_push_addons"))
    }

    @Test
    fun `signing in and what an account shares go through`() {
        listOf(
            "/auth/v1/token", "/auth/v1/user", "/auth/v1/logout", "/functions/v1/tv-logins-exchange",
            "/rest/v1/rpc/start_tv_login_session", "/rest/v1/rpc/poll_tv_login_session", "/rest/v1/rpc/sync_push_profiles",
            "/rest/v1/rpc/sync_pull_watch_progress_delta", "/rest/v1/rpc/sync_push_library_items"
        ).forEach { assertTrue(it, AccountTraffic.allows(it)) }
    }

    @Test
    fun `settings named like a key or holding a link stay on the TV`() {
        listOf("torbox_api_key", "accessToken", "client_id", "profile_pin", "manifest_url", "base_url").forEach {
            assertTrue(it, staysOnTv(it, "x"))
        }
        assertTrue(staysOnTv("epg", "https://example.org/list?u=me"))
        assertTrue(staysOnTv("rules", """[{"u":"https:\/\/example.org\/a"}]"""))
        assertTrue(staysOnTv("sources", setOf("one", "magnet:?xt=urn")))
        assertTrue(staysOnTv("https://example.org/a", true))
        assertFalse(staysOnTv("card_style", "WIDE"))
        assertFalse(staysOnTv("spinning_logo", true))
        assertFalse(staysOnTv("wallpaper", "https://image.tmdb.org/t/p/original/a.jpg"))
    }

    @Test
    fun `a TV's own profiles are added to the account it joins`() {
        val joined = joinProfiles(
            local = listOf(profile(1, "Profile 1"), profile(2, "Anna"), profile(3, "Kids", primaryAddons = true)),
            remote = listOf(profile(1, "Sam"), profile(2, "anna "))
        )
        assertEquals(listOf("Sam", "anna ", "Kids"), joined.profiles.map { it.name })
        assertTrue(joined.addsToAccount)
        assertEquals(emptyList<UserProfile>(), joined.replaced)
        assertTrue(joined.profiles.last().usesPrimaryAddons)
    }

    @Test
    fun `an empty account takes the TV's profiles`() {
        val local = listOf(profile(1, "Sam"), profile(2, "Anna"))
        val joined = joinProfiles(local, emptyList())
        assertEquals(local, joined.profiles)
        assertTrue(joined.addsToAccount)
    }

    @Test
    fun `two people in the same place are never mixed`() {
        val joined = joinProfiles(
            local = listOf(profile(1, "Sam"), profile(2, "Anna")),
            remote = listOf(profile(1, "Sam"), profile(2, "Ben"))
        )
        assertEquals(listOf("Sam", "Ben"), joined.profiles.map { it.name })
        assertEquals(listOf("Anna"), joined.replaced.map { it.name })
        assertFalse(joined.addsToAccount)
    }

    @Test
    fun `where a profile gets its sources is this TV's own choice`() {
        val kept = keepOwnSourceChoices(
            remote = listOf(profile(1, "Sam"), profile(2, "Anna"), profile(3, "New")),
            local = listOf(profile(1, "Sam"), profile(2, "Anna", primaryAddons = true))
        )
        assertEquals(listOf(false, true, true), kept.map { it.usesPrimaryAddons })
    }
}
