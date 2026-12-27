package com.nuvio.tv.core.account

import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.UserProfile

/**
 * What an account may carry between TVs. Service keys and source links stay on each TV. The server removes them too;
 * these rules make sure they are not even sent, and that a TV does not lose its own when the account's copy arrives.
 */
object AccountTraffic {
    private const val CALL = "/rest/v1/rpc/"
    private val calls = setOf(
        "start_tv_login_session", "poll_tv_login_session", "get_sync_owner", "get_sync_overview", "register_current_device",
        "sync_push_profiles", "sync_pull_profiles", "sync_delete_profile_data", "sync_copy_profile_setup",
        "sync_push_profile_settings_blob", "sync_pull_profile_settings_blob",
        "sync_push_home_catalog_settings", "sync_pull_home_catalog_settings",
        "sync_push_collections", "sync_pull_collections",
        "sync_push_watch_progress", "sync_pull_watch_progress", "sync_delete_watch_progress",
        "sync_get_watch_progress_delta_cursor", "sync_pull_watch_progress_delta",
        "sync_push_watched_items", "sync_pull_watched_items", "sync_delete_watched_items",
        "sync_get_watched_items_delta_cursor", "sync_pull_watched_items_delta",
        "sync_push_library_items", "sync_pull_library", "sync_delete_library_items",
        "sync_get_library_delta_cursor", "sync_pull_library_delta"
    )

    /** Only signing in and the calls listed here reach the server, whatever part of the app asks. */
    fun allows(path: String): Boolean = when {
        ".." in path -> false
        path.startsWith("/auth/v1/") -> true
        path == "/functions/v1/tv-logins-exchange" -> true
        else -> path.startsWith(CALL) && path.removePrefix(CALL) in calls
    }
}

private val secretName = Regex(
    "(api_?key|token|secret|passw|credential|cookie|authorization|client_?id|manifest|base_?url|(^|_)pin(_|$))",
    RegexOption.IGNORE_CASE
)
private val linkInside = Regex("""([a-z][a-z0-9+.-]*:(//|\\/\\/|%2f%2f)|magnet:|%3a%2f%2f)""", RegexOption.IGNORE_CASE)
private val pictureAddress = Regex(
    """https://(image\.tmdb\.org|images\.metahub\.space|live\.metahub\.space|episodes\.metahub\.space|m\.media-amazon\.com|""" +
        """artworks\.thetvdb\.com|media\.kitsu\.(io|app)|walter\.trakt\.tv|media\.trakt\.tv)/[^?#@]*""",
    RegexOption.IGNORE_CASE
)

/** The same as the server's own rule, except that pictures from the well-known picture hosts are no links. */
internal fun isLink(value: String): Boolean =
    linkInside.containsMatchIn(value) && !(value.length <= 500 && pictureAddress.matches(value))

/** A setting that is named like a key, or that holds a link, belongs to this TV alone. */
internal fun staysOnTv(name: String, value: Any?): Boolean =
    staysOnTvByName(name) || when (value) {
        is String -> isLink(value)
        is Set<*> -> value.any { it is String && isLink(it) }
        else -> false
    }

internal fun staysOnTvByName(name: String): Boolean = secretName.containsMatchIn(name) || isLink(name)

/**
 * [profiles] is the list both the TV and the account have from now on. [replaced] are profiles of this TV whose place
 * belongs to somebody else in the account.
 */
internal data class JoinedProfiles(
    val profiles: List<UserProfile>,
    val addsToAccount: Boolean,
    val replaced: List<UserProfile>
)

/** The first time a TV meets an account: its own profiles are added, and two people's histories are never mixed. */
internal fun joinProfiles(local: List<UserProfile>, remote: List<UserProfile>): JoinedProfiles {
    if (remote.isEmpty()) return JoinedProfiles(local, addsToAccount = true, replaced = emptyList())
    val theirs = keepOwnSourceChoices(remote, local)
    val takenPlaces = remote.associateBy { it.id }
    val added = local.filter { it.id !in takenPlaces }
    val replaced = local.filter { mine ->
        val other = takenPlaces[mine.id]
        mine.id != 1 && other != null && !other.name.trim().equals(mine.name.trim(), ignoreCase = true)
    }
    return JoinedProfiles((theirs + added).sortedBy { it.id }, addsToAccount = added.isNotEmpty(), replaced = replaced)
}

/**
 * Where a profile gets its sources, and a picture behind a link, are known to this TV only. A profile that arrives
 * from the account has no sources here yet, so it uses the main profile's.
 */
internal fun keepOwnSourceChoices(remote: List<UserProfile>, local: List<UserProfile>): List<UserProfile> {
    val mine = local.associateBy { it.id }
    return remote.map { profile ->
        val own = mine[profile.id]
        val ownPicture = own?.avatarUrl?.takeIf { isLink(it) && profile.avatarUrl == null && profile.avatarId == null }
        val ownBackground = own?.profileBackgroundUrl?.takeIf {
            isLink(it) && profile.profileBackgroundUrl == null && profile.profileBackgroundId == null
        }
        profile.copy(
            usesPrimaryAddons = own?.usesPrimaryAddons ?: (profile.id != 1),
            usesPrimaryPlugins = own?.usesPrimaryPlugins ?: (profile.id != 1),
            avatarUrl = ownPicture ?: profile.avatarUrl,
            profileBackgroundUrl = ownBackground ?: profile.profileBackgroundUrl
        )
    }
}

/**
 * Everyone signs in. A sign-in that ends by itself while Curtain is open (another device disconnected this TV) waits
 * for the next start, so it never cuts into a film.
 */
internal fun showsSignIn(state: AuthState, alreadyInside: Boolean, signedOutByPerson: Boolean): Boolean =
    state is AuthState.SignedOut && (!alreadyInside || signedOutByPerson)

/** What one opening of the app remembers about its sign-in page. */
internal class SignInGate {
    var inside = false
    /** The tests of everything else walk the app without an account. */
    var withoutThisTime = com.nuvio.tv.BuildConfig.IS_DEBUG_BUILD && System.getProperty(TEST_WITHOUT) != null

    companion object {
        const val TEST_WITHOUT = "curtain.test.withoutAccount"
    }
}

/** Whether keys and links travel with the account. They don't; the code that would do it is kept tested. */
internal object AccountKeys {
    var synced: Boolean = com.nuvio.tv.core.build.AppScope.ACCOUNT_KEYS
        @androidx.annotation.VisibleForTesting set
}
