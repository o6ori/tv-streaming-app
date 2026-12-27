package com.nuvio.tv.ui.screens.phonesetup

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.backup.BackupManager
import com.nuvio.tv.core.debrid.DebridAccountCheck
import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.core.debrid.DebridSignIn
import com.nuvio.tv.core.link.LinkProbe
import com.nuvio.tv.core.link.LinkProblem
import com.nuvio.tv.core.link.SourceLink
import com.nuvio.tv.core.link.addonBaseUrl
import com.nuvio.tv.core.link.normalizeSourceLink
import com.nuvio.tv.core.link.videoLink
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.report.LocalReport
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.SetupActions
import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.core.server.SetupBackup
import com.nuvio.tv.core.server.SetupSection
import com.nuvio.tv.core.server.SetupServer
import com.nuvio.tv.core.server.SetupService
import com.nuvio.tv.core.server.SetupState
import com.nuvio.tv.core.server.SetupWebPage
import com.nuvio.tv.core.tmdb.TmdbKeyCheck
import com.nuvio.tv.data.repository.isTrackingAddon
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.repository.TrackingAddonConsentController
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.ui.screens.addon.AddonManagementAccess
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/** What arrived from the phone, newest last, for the TV to say. */
sealed interface PhoneNews {
    data class Service(val name: String, val paid: Boolean) : PhoneNews
    data object TmdbKey : PhoneNews
    data object GamesKey : PhoneNews
    data object ScoresKey : PhoneNews
    data object WarningsKey : PhoneNews
    data class TrackerApp(val name: String) : PhoneNews
    data object SportsLink : PhoneNews
    data object PinRemoved : PhoneNews
    data class Addon(val name: String) : PhoneNews
}

enum class PhoneSetupProblem { NO_NETWORK, NO_PORT }

data class PhoneSetupUiState(
    val qr: Bitmap? = null,
    val address: String? = null,
    val problem: PhoneSetupProblem? = null,
    val news: List<PhoneNews> = emptyList(),
    val play: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PhoneSetupViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val debridSettings: DebridSettingsDataStore,
    private val signIn: DebridSignIn,
    private val addonRepository: AddonRepository,
    private val addonConsent: TrackingAddonConsentController,
    private val linkProbe: LinkProbe,
    private val tmdbKeyCheck: TmdbKeyCheck,
    private val backups: BackupManager,
    private val profileManager: ProfileManager,
    private val pinReset: ForgottenPin,
    private val localReport: LocalReport,
    private val scoresKey: com.nuvio.tv.data.mdblist.MdbListKeyCheck,
    private val warnings: com.nuvio.tv.core.warnings.ContentWarnings,
    private val trackerApps: com.nuvio.tv.core.tracking.TrackerApps,
    private val aniList: com.nuvio.tv.data.anilist.AniListAuth,
    private val sports: com.nuvio.tv.core.sports.SportsLinks,
    private val games: com.nuvio.tv.core.sports.Highlightly,
    private val scoreSettings: com.nuvio.tv.core.sports.ScoreSettings
) : ViewModel(), SetupActions {
    private val _state = MutableStateFlow(PhoneSetupUiState())
    val state: StateFlow<PhoneSetupUiState> = _state.asStateFlow()

    private var server: SetupServer? = null
    @Volatile private var question: Deferred<Boolean>? = null

    /** The profile whose PIN was forgotten; the page then does nothing else. */
    private var pinOf: Int? = null

    /** Opens the page for the phone; the screen calls it whenever it comes to the front. */
    fun open(address: String? = DeviceIpAddress.get(context), forgottenPinOf: Int? = null, report: Boolean = false) {
        if (server != null) return
        pinOf = forgottenPinOf
        val profile = profileManager.activeProfile
        val sections = SetupSection.entries.filter { section ->
            if (forgottenPinOf != null) section == SetupSection.PIN else if (report) section == SetupSection.REPORT else when (section) {
                SetupSection.LINKS -> !AddonManagementAccess.isReadOnly(profile)
                // As in settings: a backup holds every profile, so only the main one has it.
                SetupSection.BACKUP -> profile?.isPrimary != false
                SetupSection.SERVICES, SetupSection.SPORTS, SetupSection.GAMES, SetupSection.TMDB, SetupSection.SCORES, SetupSection.WARNINGS, SetupSection.TRACKERS, SetupSection.ANILIST -> true
                SetupSection.PIN, SetupSection.REPORT -> false
            }
        }.toSet()
        val started = address?.let { SetupServer.start(sections, { shown, token -> SetupWebPage.html(context, shown, token) }, this) }
        server = started
        val url = started?.let { "http://$address${it.path}" }
        _state.update {
            it.copy(
                qr = url?.let { text -> QrCodeGenerator.generate(text, 512) },
                address = url,
                problem = when {
                    address == null -> PhoneSetupProblem.NO_NETWORK
                    started == null -> PhoneSetupProblem.NO_PORT
                    else -> null
                }
            )
        }
    }

    /** Closes the page: the screen is gone or behind something else, and the old code no longer works. */
    fun close() {
        server?.stop()
        server = null
        _state.update { it.copy(qr = null, address = null) }
    }

    fun played() = _state.update { it.copy(play = null) }

    override fun state(): SetupState = runBlocking {
        val settings = debridSettings.settings.first()
        SetupState(
            services = DebridProviders.visible().map { SetupService(it.id, it.displayName, settings.apiKeyFor(it.id).isNotBlank()) },
            addons = addonRepository.getInstalledAddons().first().map { it.displayName },
            sports = sports.all.value.map { it.name },
            hasGamesKey = scoreSettings.hasKey.value,
            hasTmdbKey = com.nuvio.tv.core.tmdb.TmdbKey.own.isNotBlank(),
            hasScoresKey = scoresKey.has(),
            hasWarningsKey = warnings.has(),
            hasTraktApp = trackerApps.trakt() != null,
            hasAniList = aniList.state.value.isSignedIn,
            hasSimklApp = trackerApps.simklId().isNotEmpty(),
            backups = backups.files.list().map { SetupBackup(it.id, it.displayName) }
        )
    }

    override fun connectService(id: String, key: String): SetupAnswer = runBlocking {
        val provider = DebridProviders.visible().firstOrNull { it.id == id } ?: return@runBlocking SetupAnswer.WRONG_SHAPE
        val check = signIn.checkAccount(provider.id, key)
        val paid = check != DebridAccountCheck.NO_PAID_PLAN
        when (check) {
            DebridAccountCheck.REFUSED -> SetupAnswer.REFUSED
            DebridAccountCheck.UNREACHABLE -> SetupAnswer.UNREACHABLE
            DebridAccountCheck.OK, DebridAccountCheck.NO_PAID_PLAN -> {
                debridSettings.setProviderApiKey(provider.id, key)
                tell(PhoneNews.Service(provider.displayName, paid))
                if (paid) SetupAnswer.SAVED else SetupAnswer.SAVED_NO_PAID_PLAN
            }
        }
    }

    override fun saveTmdbKey(key: String): SetupAnswer = runBlocking {
        when (tmdbKeyCheck.save(key)) {
            TmdbKeyCheck.Result.SAVED -> SetupAnswer.SAVED.also { tell(PhoneNews.TmdbKey) }
            TmdbKeyCheck.Result.WRONG_SHAPE -> SetupAnswer.WRONG_SHAPE
            TmdbKeyCheck.Result.REFUSED -> SetupAnswer.REFUSED
            TmdbKeyCheck.Result.NO_ANSWER -> SetupAnswer.UNREACHABLE
        }
    }

    override fun saveGamesKey(key: String): SetupAnswer = runBlocking {
        games.saveKey(key).also { if (it == SetupAnswer.SAVED) tell(PhoneNews.GamesKey) }
    }

    override fun saveScoresKey(key: String): SetupAnswer = runBlocking {
        scoresKey.save(key).also { if (it == SetupAnswer.SAVED) tell(PhoneNews.ScoresKey) }
    }

    override fun saveWarningsKey(key: String): SetupAnswer = runBlocking {
        if (key.isBlank()) SetupAnswer.WRONG_SHAPE
        else warnings.saveKey(key).also { if (it == SetupAnswer.SAVED) tell(PhoneNews.WarningsKey) }
    }

    override fun saveTrackerApp(service: String, id: String): SetupAnswer = runBlocking {
        val (name, answer) = when (service) {
            "trakt" -> "Trakt" to trackerApps.saveTrakt(id)
            "simkl" -> "Simkl" to trackerApps.saveSimkl(id)
            else -> return@runBlocking SetupAnswer.WRONG_SHAPE
        }
        answer.also { if (it == SetupAnswer.SAVED) tell(PhoneNews.TrackerApp(name)) }
    }

    override fun signInToAniList(token: String): SetupAnswer = runBlocking {
        aniList.signIn(token).also { if (it == SetupAnswer.SAVED) tell(PhoneNews.Service("AniList", paid = true)) }
    }

    override fun addSportsLink(link: String): SetupAnswer = runBlocking {
        sports.add(link).also { if (it == SetupAnswer.SAVED) tell(PhoneNews.SportsLink) }
    }

    override fun openLink(link: String): SetupAnswer = runBlocking {
        videoLink(link)?.let { return@runBlocking play(it) }
        val known = normalizeSourceLink(link)
        if (known is SourceLink.Rejected) {
            return@runBlocking if (known.reason == LinkProblem.TORRENT) SetupAnswer.TORRENT else SetupAnswer.NOT_A_LINK
        }
        val url = addonBaseUrl(link) ?: return@runBlocking SetupAnswer.NOT_A_LINK
        when (val found = addonRepository.fetchAddon(url)) {
            is NetworkResult.Success -> {
                val answer = addonConsent.request(url, found.data, tracking = found.data.isTrackingAddon)
                question = answer
                viewModelScope.launch { if (answer.await()) tell(PhoneNews.Addon(found.data.displayName)) }
                SetupAnswer.ASK_ON_TV
            }
            else -> {
                val direct = (known as? SourceLink.Direct)?.url
                if (direct != null && linkProbe.isVideo(direct)) play(direct) else SetupAnswer.NOT_AN_ADDON
            }
        }
    }

    private fun play(url: String): SetupAnswer {
        _state.update { it.copy(play = url) }
        return SetupAnswer.PLAYING
    }

    override fun addonAnswer(): SetupAnswer {
        val asked = question ?: return SetupAnswer.NOT_ADDED
        return when {
            !asked.isCompleted -> SetupAnswer.ASK_ON_TV
            asked.isCancelled || !asked.getCompleted() -> SetupAnswer.NOT_ADDED
            else -> SetupAnswer.ADDED
        }
    }

    override fun backup(id: String): ByteArray? = backups.files.readBytes(id)

    override fun restore(text: String): SetupAnswer =
        if (backups.receive(text)) SetupAnswer.CHECK_TV else SetupAnswer.NOT_A_BACKUP

    override fun report(): String = runBlocking { localReport.text() }

    override fun removePin(key: String): SetupAnswer = runBlocking {
        val profile = pinOf ?: return@runBlocking SetupAnswer.NOT_THE_KEY
        if (!pinReset.reset(profile, key)) return@runBlocking SetupAnswer.NOT_THE_KEY
        tell(PhoneNews.PinRemoved)
        SetupAnswer.PIN_REMOVED
    }

    private fun tell(news: PhoneNews) = _state.update { it.copy(news = it.news - news + news) }

    override fun onCleared() {
        close()
        super.onCleared()
    }
}
