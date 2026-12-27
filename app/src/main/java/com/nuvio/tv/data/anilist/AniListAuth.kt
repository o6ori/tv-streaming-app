package com.nuvio.tv.data.anilist

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.data.local.AuthSessionNoticeDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Who is signed in on a profile. [ended] is set when AniList took the sign-in back, until there is a new one. */
class AniListAccount(val profileId: Int, val name: String = "", internal val token: String = "", val ended: Boolean = false) {
    val isSignedIn: Boolean get() = token.isNotEmpty()

    // The token must not end up in a log.
    override fun toString() = "AniListAccount(profile=$profileId, signedIn=$isSignedIn, ended=$ended)"
}

interface AniListKept {
    fun read(profileId: Int): String?
    fun write(profileId: Int, value: String?)

    /** Called when sign-ins were taken away from outside, with a profile or with everything. */
    var whenCleared: () -> Unit
}

/**
 * AniList gives a token on its own page, which the viewer pastes on the phone page. It lasts a year and cannot be
 * renewed, so when it is over the viewer is told once and nothing is sent until there is a new one.
 */
@Singleton
class AniListAuth internal constructor(
    private val api: AniListApi,
    private val kept: AniListKept,
    private val profileId: StateFlow<Int>,
    private val tellEnded: suspend () -> Unit,
    scope: CoroutineScope
) {
    @Inject
    constructor(kept: AniListTokenFile, api: AniListApi, profiles: ProfileManager, notices: AuthSessionNoticeDataStore) : this(
        api, kept, profiles.activeProfileId, notices::markAniListEnded, CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    private val account = MutableStateFlow(AniListAccount(profileId.value))
    val state: StateFlow<AniListAccount> = account.asStateFlow()

    init {
        kept.whenCleared = { load(profileId.value) }
        scope.launch { profileId.collect(::load) }
    }

    @Synchronized
    private fun load(profile: Int) {
        val json = kept.read(profile)?.let { runCatching { JSONObject(it) }.getOrNull() }
        account.value = AniListAccount(profile, json?.optString(NAME).orEmpty(), json?.optString(TOKEN).orEmpty(), json?.optBoolean(ENDED) == true)
    }

    @Synchronized
    private fun keep(next: AniListAccount) {
        kept.write(
            next.profileId,
            if (!next.isSignedIn && !next.ended) null
            else JSONObject().put(NAME, next.name).put(TOKEN, next.token).put(ENDED, next.ended).toString()
        )
        if (profileId.value == next.profileId) account.value = next
    }

    suspend fun signIn(pasted: String): SetupAnswer {
        val token = pasted.filterNot(Char::isWhitespace)
        if (token.length !in 40..8_000 || token.any { it !in '!'..'~' }) return SetupAnswer.WRONG_SHAPE
        val profile = profileId.value
        return try {
            val name = api.ask(token, "query{Viewer{id name}}").optJSONObject("Viewer")?.optString("name").orEmpty()
            keep(AniListAccount(profile, name, token))
            SetupAnswer.SAVED
        } catch (_: AniListSignInEnded) {
            SetupAnswer.REFUSED
        } catch (_: IOException) {
            SetupAnswer.UNREACHABLE
        }
    }

    fun signOut() = keep(AniListAccount(profileId.value))

    /** [ask] with the account's token. A refused token ends the sign-in and is told to the viewer once. */
    suspend fun ask(account: AniListAccount, query: String, variables: Map<String, Any>): JSONObject = try {
        api.ask(account.token, query, variables)
    } catch (error: AniListSignInEnded) {
        if (state.value.token == account.token && account.isSignedIn) {
            keep(AniListAccount(account.profileId, account.name, ended = true))
            tellEnded()
        }
        throw error
    }

    private companion object {
        const val NAME = "name"
        const val TOKEN = "token"
        const val ENDED = "ended"
    }
}

/** Holds the sign-ins. Apart from [AniListAuth], which needs the profiles, while the profiles need this to clear up. */
@Singleton
class AniListTokenFile @Inject constructor(@ApplicationContext context: Context) : AniListKept, ProfileScopedCredentialStore {
    private val file by lazy { ProtectedProfilePreferences(context, "anilist_auth", "tv.streamapp.player.anilist.v1") }

    @Volatile
    override var whenCleared: () -> Unit = {}

    override fun read(profileId: Int) = file.read(profileId)
    override fun write(profileId: Int, value: String?) = file.write(profileId, value)

    override fun removeProfile(profileId: Int) {
        file.write(profileId, null)
        whenCleared()
    }

    override fun clearAllProfiles() {
        file.clear()
        whenCleared()
    }
}
