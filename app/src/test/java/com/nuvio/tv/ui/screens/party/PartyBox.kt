package com.nuvio.tv.ui.screens.party

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.party.PartyFriendStore
import com.nuvio.tv.core.party.PartyRuntime
import com.nuvio.tv.core.party.nuvio.PartyRepository
import com.nuvio.tv.core.party.nuvio.PartyUiState
import com.nuvio.tv.core.privacy.PrivateViewing
import com.nuvio.tv.core.profile.LocalProfileAvatars
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.KidsLock
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.data.remote.supabase.AvatarRepository
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.domain.model.MemberAccess
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.robolectric.Shadows.shadowOf
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** The real [PartyRuntime] of a TV with the profiles Sam (1) and Kim (2) and no way to the internet. */
internal class PartyBox {
    val context: Context = ApplicationProvider.getApplicationContext()
    val friends = PartyFriendStore(context)
    val nuvio = mockk<PartyRepository>(relaxed = true) {
        every { canUse } returns MutableStateFlow(true)
        every { state } returns MutableStateFlow(PartyUiState())
        every { playback } returns MutableStateFlow(null)
    }

    /** Every host the party tried to reach. */
    val called = CopyOnWriteArrayList<String>()

    val active = MutableStateFlow(1)
    val limits = HashMap<Int, RatingLimit>()
    val pins = MutableStateFlow(mapOf(1 to true))
    private val people = listOf(
        UserProfile(id = 1, name = "Sam", avatarColorHex = "#336699"),
        UserProfile(id = 2, name = "Kim", avatarColorHex = "#993366"),
    )
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } returns active
        every { activeProfileReady } returns MutableStateFlow(true)
        every { profiles } returns MutableStateFlow(people)
        every { activeProfile } answers { people.first { it.id == active.value } }
    }
    private val locks = mockk<ProfileLockStateDataStore> { every { pinEnabled } returns pins }
    val privateViewing = PrivateViewing(context, profiles)
    val kidsLock = KidsLock(
        limits = mockk<RatingLimitGate>(relaxed = true) { every { activeLimit() } answers { this@PartyBox.limits[active.value] } },
        profiles = profiles,
        locks = locks,
        clock = KidsLock.Clock(),
    )

    fun runtime() = PartyRuntime(
        context = context,
        okHttpClient = OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String): Nothing {
                called += hostname
                throw UnknownHostException(hostname)
            }
        }).build(),
        profileManager = profiles,
        avatarRepository = mockk<AvatarRepository>(relaxed = true) {
            coEvery { getAvatarCatalog(any()) } returns emptyList()
            every { getAvatarImageUrl(any(), any()) } returns null
        },
        profileLocks = locks,
        localAvatars = LocalProfileAvatars(context),
        friendStore = friends,
        memberAccess = mockk<MemberAccessRepository> { every { access } returns MutableStateFlow(MemberAccess()) },
        nuvioParties = nuvio,
        privateViewing = privateViewing,
        kidsLock = kidsLock,
    )

    /** Lets the party's clock run for [seconds] and its background thread catch up. */
    fun pass(seconds: Int) = repeat(seconds) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        Thread.sleep(20)
    }
}
