package com.nuvio.tv.ui.screens.phonesetup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.backup.BackupManager
import com.nuvio.tv.core.debrid.DebridAccountCheck
import com.nuvio.tv.core.debrid.DebridSignIn
import com.nuvio.tv.core.link.LinkProbe
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.core.server.SetupSection
import com.nuvio.tv.core.server.SetupWebPage
import com.nuvio.tv.core.tmdb.TmdbKey
import com.nuvio.tv.core.tmdb.TmdbKeyCheck
import com.nuvio.tv.data.repository.isTrackingAddon
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.repository.TrackingAddonConsentController
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.domain.repository.AddonRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

private const val ADDON = "https://addon.example/key=SECRET/manifest.json"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PhoneSetupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val debrid = mockk<DebridSettingsDataStore>(relaxed = true) { every { settings } returns flowOf(DebridSettings()) }
    private val signIn = mockk<DebridSignIn>()
    private val found = mockk<Addon>(relaxed = true) { every { displayName } returns "Some addon"; every { isTrackingAddon } returns false }
    private val addons = mockk<AddonRepository>(relaxed = true) {
        every { getInstalledAddons() } returns flowOf(listOf(found))
        coEvery { fetchAddon(any()) } returns NetworkResult.Success(found)
    }
    private val consent = TrackingAddonConsentController(addons)
    private val probe = mockk<LinkProbe>()
    private val tmdb = mockk<TmdbKeyCheck>()
    private val backups = mockk<BackupManager>(relaxed = true)
    private val profiles = mockk<ProfileManager> { every { activeProfile } returns null }
    private val forgotten = mockk<ForgottenPin> { coEvery { reset(any(), any()) } returns false; coEvery { reset(1, "the full key") } returns true }
    private val scoresKey = mockk<com.nuvio.tv.data.mdblist.MdbListKeyCheck>()
    private val games = mockk<com.nuvio.tv.core.sports.Highlightly> { coEvery { saveKey("SECRET") } returns SetupAnswer.SAVED }
    private val scoreSettings = mockk<com.nuvio.tv.core.sports.ScoreSettings> {
        every { hasKey } returns kotlinx.coroutines.flow.MutableStateFlow(true)
    }
    private val sports = mockk<com.nuvio.tv.core.sports.SportsLinks> {
        every { all } returns kotlinx.coroutines.flow.MutableStateFlow(listOf(com.nuvio.tv.core.sports.SportsLink.Playlist("https://l.example/SECRET", "l.example")))
        coEvery { add(any()) } returns SetupAnswer.SAVED
    }
    private lateinit var model: PhoneSetupViewModel

    @Before
    fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { scoresKey.has() } returns false
        model = PhoneSetupViewModel(context, debrid, signIn, addons, consent, probe, tmdb, backups, profiles, forgotten, mockk { coEvery { text() } returns "the report" }, scoresKey, mockk(relaxed = true), mockk(relaxed = true),
            mockk { every { state } returns kotlinx.coroutines.flow.MutableStateFlow(com.nuvio.tv.data.anilist.AniListAccount(1)) }, sports, games, scoreSettings)
    }

    @After
    fun stop() {
        model.close()
        Dispatchers.resetMain()
    }

    private fun code(address: String): Int = (URL(address).openConnection() as HttpURLConnection).responseCode

    @Test
    fun `the page lives as long as the screen and an old code is dead`() {
        model.open("127.0.0.1")
        val address = model.state.value.address!!
        assertEquals(200, code(address))
        model.close()
        assertNull(model.state.value.qr)
        assertTrue(runCatching { code(address) }.isFailure)
        model.open("127.0.0.1")
        assertFalse(address == model.state.value.address)
    }

    @Test
    fun `a key for games is tried and its presence told`() {
        assertEquals(SetupAnswer.SAVED, model.saveGamesKey("SECRET"))
        assertTrue(model.state().hasGamesKey)
        assertEquals(listOf<PhoneNews>(PhoneNews.GamesKey), model.state.value.news)
    }

    @Test
    fun `a sports link is kept for sports and named without its address`() {
        assertEquals(SetupAnswer.SAVED, model.addSportsLink("https://l.example/SECRET"))
        assertEquals(listOf(PhoneNews.SportsLink), model.state.value.news)
        assertEquals(listOf("l.example"), model.state().sports)
        coVerify(exactly = 0) { addons.addAddon(any()) }
    }

    @Test
    fun `without a network the screen says so`() {
        model.open(null)
        assertEquals(PhoneSetupProblem.NO_NETWORK, model.state.value.problem)
    }

    @Test
    fun `an addon is added only after OK on the TV`() = runBlocking {
        assertEquals(SetupAnswer.ASK_ON_TV, model.openLink(ADDON))
        assertEquals(SetupAnswer.ASK_ON_TV, model.addonAnswer())
        coVerify(exactly = 0) { addons.addAddon(any()) }
        consent.install()
        assertEquals(SetupAnswer.ADDED, model.addonAnswer())
        coVerify(exactly = 1) { addons.addAddon("https://addon.example/key=SECRET") }
        assertEquals(listOf(PhoneNews.Addon("Some addon")), model.state.value.news)
    }

    @Test
    fun `an addon refused on the TV is not added`() {
        model.openLink(ADDON)
        consent.dismiss()
        assertEquals(SetupAnswer.NOT_ADDED, model.addonAnswer())
        coVerify(exactly = 0) { addons.addAddon(any()) }
    }

    @Test
    fun `links that are no addon`() {
        assertEquals(SetupAnswer.PLAYING, model.openLink("https://files.example/film.mkv"))
        assertEquals("https://files.example/film.mkv", model.state.value.play)
        assertEquals(SetupAnswer.TORRENT, model.openLink("magnet:?xt=urn:btih:abc"))
        assertEquals(SetupAnswer.NOT_A_LINK, model.openLink("hello there"))
        coEvery { addons.fetchAddon(any()) } returns NetworkResult.Error("no")
        coEvery { probe.isVideo(any()) } returns false
        assertEquals(SetupAnswer.NOT_AN_ADDON, model.openLink("https://files.example/page"))
    }

    @Test
    fun `a key is kept only when the service takes it`() {
        coEvery { signIn.checkAccount("alldebrid", any()) } returns DebridAccountCheck.REFUSED
        assertEquals(SetupAnswer.REFUSED, model.connectService("alldebrid", "bad"))
        coVerify(exactly = 0) { debrid.setProviderApiKey(any(), any()) }
        coEvery { signIn.checkAccount("alldebrid", any()) } returns DebridAccountCheck.OK
        assertEquals(SetupAnswer.SAVED, model.connectService("alldebrid", "good"))
        coVerify(exactly = 1) { debrid.setProviderApiKey("alldebrid", "good") }
        assertEquals(SetupAnswer.WRONG_SHAPE, model.connectService("linksnappy", "good"))
    }

    @Test
    fun `the page has a word for every answer and loads nothing from elsewhere`() {
        val page = SetupWebPage.html(context, SetupSection.entries.toSet(), "abc123")
        SetupAnswer.entries.forEach { assertTrue(it.name, page.contains("\"${it.name}\":")) }
        // A link to press is fine; a picture, script or style from elsewhere is not.
        assertFalse(Regex("""(src=|<link[^>]*href=|url\()["']?https?:""").containsMatchIn(page))
        val state = model.state()
        assertEquals(listOf("Some addon"), state.addons)
        assertFalse(state.toString().contains("SECRET"))
    }

    @Test
    fun `a TMDB key in capitals or with spaces is the same key`() {
        TmdbKey.init(context)
        val key = "0123456789abcdef0123456789abcdef"
        assertTrue(TmdbKey.looksRight(" 01234567 89ABCDEF 01234567 89ABCDEF\n"))
        TmdbKey.save(" 01234567 89ABCDEF 01234567 89ABCDEF\n")
        assertEquals(key, TmdbKey.own)
        TmdbKey.save("")
    }

    @Test
    fun `the page for a forgotten PIN does that and nothing else`() {
        assertEquals("not opened for a PIN", SetupAnswer.NOT_THE_KEY, model.removePin("the full key"))
        model.open("127.0.0.1", forgottenPinOf = 1)
        assertEquals(SetupAnswer.NOT_THE_KEY, model.removePin("a guess"))
        assertEquals(SetupAnswer.PIN_REMOVED, model.removePin("the full key"))
        assertEquals(listOf(PhoneNews.PinRemoved), model.state.value.news)
    }
}
