package com.nuvio.tv.core.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.auth.SignOutSafetyCopy
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.UserProfile
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.result.PostgrestResult
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.http.Headers
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A TV and an account that keeps what it is sent, as the server does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ProfileJoiningTest {
    private val pending = AccountPendingChanges(ApplicationProvider.getApplicationContext<Context>())
    private val onTv = MutableStateFlow<List<UserProfile>>(emptyList())
    private val account = sortedMapOf<Int, String>()
    private val sent = mutableListOf<String>()
    private var reachable = true
    private var copies = 0

    private val auth = mockk<AuthManager>(relaxed = true) {
        every { authState } returns MutableStateFlow(AuthState.FullAccount("me", "me@example.invalid"))
        coEvery { refreshSessionIfJwtExpired(any()) } returns false
    }
    private val server = mockk<Postgrest> {
        every { serializer } returns KotlinXSerializer(Json { ignoreUnknownKeys = true })
    }
    private val service: ProfileSyncService

    init {
        coEvery { server.rpc("sync_pull_profiles") } answers {
            answer(account.entries.joinToString(",", "[", "]") { """{"profile_index":${it.key},"name":"${it.value}","avatar_color_hex":"#1E88E5"}""" })
        }
        coEvery { server.rpc("sync_push_profiles", any<JsonObject>()) } answers {
            val body = secondArg<JsonObject>()
            val result = answer("null")
            sent += body.toString()
            account.clear()
            Regex(""""profile_index":(\d+),"name":"([^"]*)"""").findAll(body.toString()).forEach { account[it.groupValues[1].toInt()] = it.groupValues[2] }
            result
        }
        coEvery { server.rpc("sync_delete_profile_data", any<JsonObject>()) } answers {
            val id = Regex(""""p_profile_id":(\d+)""").find(secondArg<JsonObject>().toString())!!.groupValues[1].toInt()
            answer("null").also { account.remove(id) }
        }
        val store = mockk<ProfileDataStore>(relaxed = true) {
            coEvery { replaceAllProfilesIfCurrent(any(), any()) } answers { onTv.value = firstArg(); true }
        }
        val manager = mockk<ProfileManager>(relaxed = true) {
            every { profiles } returns onTv
            coEvery { publishRemoteProfiles(any(), any()) } coAnswers { secondArg<suspend () -> Boolean>().invoke() }
        }
        service = ProfileSyncService(
            auth, server, store, manager, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), pending,
            dagger.Lazy { SignOutSafetyCopy { copies++ } }
        )
    }

    private fun answer(json: String): PostgrestResult {
        if (!reachable) throw IOException("no connection")
        return PostgrestResult(json, Headers.Empty, server)
    }

    private fun tv(vararg people: Pair<Int, String>) {
        onTv.value = people.map { (id, name) -> UserProfile(id = id, name = name, avatarColorHex = "#1E88E5") }
    }

    private fun namesOnTv() = onTv.value.map { it.id to it.name }

    @Test
    fun `the first TV gives a new account its profiles`() = runBlocking {
        tv(1 to "Main", 2 to "Kids")
        assertTrue(service.pullFromRemote().isSuccess)
        assertEquals(mapOf(1 to "Main", 2 to "Kids"), account.toMap())
        assertEquals(listOf(1 to "Main", 2 to "Kids"), namesOnTv())
        assertEquals(0, copies)
    }

    @Test
    fun `a second TV brings its own profiles along and loses none`() = runBlocking {
        account.putAll(mapOf(1 to "Main", 2 to "Kids"))
        tv(1 to "Living room", 3 to "Guest")
        assertTrue(service.pullFromRemote().isSuccess)
        assertEquals(listOf(1 to "Main", 2 to "Kids", 3 to "Guest"), namesOnTv())
        assertEquals(mapOf(1 to "Main", 2 to "Kids", 3 to "Guest"), account.toMap())
        assertEquals(0, copies)
    }

    @Test
    fun `a copy is saved before somebody else's profile takes a place`() = runBlocking {
        account.putAll(mapOf(1 to "Main", 2 to "Kids"))
        tv(1 to "Main", 2 to "Grandma")
        assertTrue(service.pullFromRemote().isSuccess)
        assertEquals(listOf(1 to "Main", 2 to "Kids"), namesOnTv())
        assertEquals(1, copies)
    }

    @Test
    fun `once joined a profile removed on another TV goes away here too`() = runBlocking {
        tv(1 to "Main", 2 to "Kids")
        service.pullFromRemote()
        account.remove(2)
        service.pullFromRemote(force = true)
        assertEquals(listOf(1 to "Main"), namesOnTv())
    }

    @Test
    fun `changes made with no connection arrive later instead of being undone`() = runBlocking {
        tv(1 to "Main", 2 to "Kids")
        service.pullFromRemote()
        reachable = false
        tv(1 to "Main", 3 to "New")
        assertTrue(service.pushToRemote().isFailure)
        assertTrue(service.deleteProfileData(2).isFailure)
        assertTrue(service.pullFromRemote(force = true).isFailure)
        assertEquals(listOf(1 to "Main", 3 to "New"), namesOnTv())
        reachable = true
        assertTrue(service.pullFromRemote(force = true).isSuccess)
        assertEquals(mapOf(1 to "Main", 3 to "New"), account.toMap())
        assertEquals(listOf(1 to "Main", 3 to "New"), namesOnTv())
    }

    @Test
    fun `a picture behind a link stays on the TV and is not sent`() = runBlocking {
        val link = "https://pictures.example.invalid/me.png?token=abc"
        onTv.value = listOf(UserProfile(id = 1, name = "Main", avatarColorHex = "#1E88E5", avatarUrl = link, profileBackgroundUrl = link))
        service.pullFromRemote()
        service.pullFromRemote(force = true)
        assertFalse(sent.any { "example.invalid" in it })
        assertEquals(link, onTv.value.single().avatarUrl)
        assertEquals(link, onTv.value.single().profileBackgroundUrl)
    }
}
