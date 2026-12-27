package com.nuvio.tv.smoke

import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import com.nuvio.tv.MainActivity
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.repository.WatchProgressRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * Two TVs of one person, each starting empty, against the real database rules on this machine. Needs the server of the
 * accounts repository (tests/server.mjs), whose address is in CURTAIN_ACCOUNT_SERVER; without it nothing is tested.
 */
@RunWith(RobolectricTestRunner::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AccountWalkTest : AppWalk() {
    private val server = System.getenv("CURTAIN_ACCOUNT_SERVER")
    private val http = OkHttpClient()

    private fun ask(path: String, body: String): String =
        http.newCall(Request.Builder().url("$server$path").post(body.toRequestBody()).build()).execute().use { it.body.string() }
    private fun sql(query: String) = JSONObject(ask("/test/sql", query)).getString("rows")
    private fun code() = sql("select code from private.tv_logins order by created_at desc limit 1")

    @Before
    fun serverRuns() = assumeTrue("no account server", server != null)

    private fun ActivityScenario<out MainActivity>.waitUntil(what: String, check: () -> Boolean) {
        repeat(60) {
            if (check()) return
            settle(10)
        }
        picture("stuck")
        throw AssertionError("never happened: $what")
    }

    private fun <T> ActivityScenario<out MainActivity>.ask(block: suspend (MainActivity) -> T): T {
        var answer: Result<T>? = null
        onActivity { activity -> answer = runCatching { runBlocking { block(activity) } } }
        return answer!!.getOrThrow()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> Any.part(name: String): T = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this) as T
    private val MainActivity.progress: WatchProgressRepository get() = startupSyncService.part("watchProgressRepository")
    private val MainActivity.services: DebridSettingsDataStore
        get() = startupSyncService.part<Any>("providerCredentialSyncService").part("debridSettingsDataStore")

    private fun ActivityScenario<out MainActivity>.signIn() {
        waitUntil("a code on the TV") { code().isNotEmpty() }
        settle(20)
        assertEquals("true", ask("/test/approve", """{"code":"${code()}","email":"wanda@example.invalid"}"""))
        waitUntil("signed in") { ask { it.authManager.authState.value is AuthState.FullAccount } }
    }

    private fun film(id: String, name: String) = WatchProgress(
        contentId = id, contentType = "movie", name = name, poster = null, backdrop = null, logo = null, videoId = id,
        season = null, episode = null, episodeTitle = null, position = 600_000, duration = 6_000_000,
        lastWatched = System.currentTimeMillis(), addonBaseUrl = "https://secret-source.example/abc"
    )

    @Test
    fun a_theFirstTvGivesItsThingsToTheAccount() {
        ask("/test/down", "false")
        sql("delete from auth.users; delete from private.tv_logins;")
        sql("update private.app_settings set value = 'https://o6ori.github.io/tv-streaming-app/' where name = 'sign_in_page'")
        walk(signsIn = true) { app ->
            app.waitUntil("a code on the TV") { code().isNotEmpty() }
            app.settle(20)
            app.picture("a1-sign-in")
            // What a TV in use already has when the update brings accounts.
            app.ask { tv ->
                tv.services.setTorboxApiKey("very-secret-key")
                tv.profileManager.createProfile("Kids", "#1E88E5", usesPrimaryAddons = true)
                tv.progress.saveProgress(film("tt1254207", "Big Buck Bunny"))
                tv.libraryRepository.toggleDefault(LibraryEntryInput(itemId = "tt1727587", itemType = "movie", title = "Sintel"))
                tv.themeDataStore.setScreensaverTimeoutMinutes(7)
            }
            app.signIn()
            app.picture("a2-signing-in")
            app.waitUntil("the profiles in the account") { sql("select count(*) from public.profiles") == "2" }
            app.settle(40)
            app.picture("a3-inside")
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            app.picture("a4-after-the-profile")
            app.waitUntil("the film in the account") { sql("select content_id from public.watch_progress") == "tt1254207" }
            app.waitUntil("the list in the account") { "tt1727587" in sql("select content_id from public.library_items") }
            app.waitUntil("the settings in the account") { sql("select count(*) from public.setting_blobs") != "0" }
            assertEquals("the key is still on the TV", "very-secret-key", app.ask { it.services.settings.first().torboxApiKey })

            // With no connection everything goes on, and arrives later.
            ask("/test/down", "true")
            app.ask { it.progress.saveProgress(film("tt2285752", "Tears of Steel")) }
            app.ask { it.libraryRepository.toggleDefault(LibraryEntryInput(itemId = "tt0807840", itemType = "movie", title = "Elephants Dream")) }
            app.settle(60)
            app.picture("a5-no-server")
            assertFalse("nothing arrives while it is down", "tt2285752" in sql("select content_id from public.watch_progress"))
            assertTrue(app.ask { it.authManager.authState.value is AuthState.FullAccount })
            ask("/test/down", "false")
            // The app asks again on its own after a while; two requests within half a minute count as one.
            ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
            app.ask { it.startupSyncService.requestSyncNow() }
            app.waitUntil("the film watched with no connection") { "tt2285752" in sql("select content_id from public.watch_progress") }
            app.waitUntil("the list changed with no connection") { "tt0807840" in sql("select content_id from public.library_items") }

            val sent = ask("/test/log", "")
            assertFalse("no key was sent", "very-secret-key" in sent)
            assertFalse("no source link was sent", "secret-source" in sent)
            assertFalse("no add-on address was sent", Regex("""127\.0\.0\.1:\d+(/|\\/)manifest""").containsMatchIn(sent))
        }
    }

    @Test
    fun b_theSecondTvGetsThem() = walk(signsIn = true) { app ->
        app.signIn()
        app.waitUntil("the profiles on this TV") { app.ask { tv -> tv.profileManager.profiles.value.map { it.name } }.contains("Kids") }
        app.settle(40)
        app.picture("b1-inside")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.waitUntil("the films on this TV") {
            app.ask { it.progress.allProgress.first() }.map { it.contentId }.containsAll(listOf("tt1254207", "tt2285752"))
        }
        app.waitUntil("the list on this TV") { app.ask { it.libraryRepository.isInLibrary("tt1727587", "movie").first() } }
        app.waitUntil("the settings on this TV") { app.ask { it.themeDataStore.screensaverTimeoutMinutes.first() } == 7 }
        app.settle(40)
        app.picture("b2-home")
        app.press(KeyEvent.KEYCODE_DPAD_UP, 10)
        repeat(4) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4) }
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("b2-settings")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("b2-settings-inside")
        // Another device disconnects this TV: nothing is lost, and nothing gets in the way until the next start.
        sql("delete from auth.sessions")
        app.ask { it.authManager.signOut() }
        app.settle(40)
        app.picture("b3-signed-out")
        assertTrue(app.ask { tv -> tv.profileManager.profiles.value.map { it.name } }.contains("Kids"))
    }
}
