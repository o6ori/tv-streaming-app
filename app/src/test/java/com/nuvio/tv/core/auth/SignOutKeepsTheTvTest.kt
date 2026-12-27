package com.nuvio.tv.core.auth

import com.nuvio.tv.data.local.AuthSessionNoticeDataStore
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.ServerConfiguration
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

class SignOutKeepsTheTvTest {
    private val auth = mockk<Auth>(relaxed = true).also {
        // Says nothing: a first "still loading" could otherwise arrive after the sign-out checked here.
        every { it.sessionStatus } returns mockk<StateFlow<SessionStatus>> {
            every { value } returns SessionStatus.Initializing
            coEvery { collect(any()) } coAnswers { awaitCancellation() }
        }
    }
    private val notices = mockk<AuthSessionNoticeDataStore>(relaxed = true)
    private val reset = mockk<AccountLocalDataResetService>(relaxed = true)

    private fun withManager(check: suspend (AuthManager) -> Unit) = runBlocking {
        val config = mockk<ServerConfiguration>(relaxed = true)
        every { config.isCustom } returns false
        val client = OkHttpClient()
        val manager = AuthManager(
            auth, mockk(relaxed = true), client, client, notices, reset, mockk(relaxed = true), config,
            dagger.Lazy { SignOutSafetyCopy {} }, mockk(relaxed = true)
        )
        try {
            check(manager)
        } finally {
            val scope = manager.javaClass.getDeclaredField("scope").apply { isAccessible = true }.get(manager) as CoroutineScope
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test
    fun `signing out keeps everything on the TV and remembers whose it is`() = withManager { manager ->
        manager.signOut()

        coVerify(exactly = 0) { reset.clearAfterSignOut() }
        coVerifyOrder {
            notices.markDataKeptForLastAccount()
            notices.markNuvioExplicitLogout(keepDataOwner = true)
        }
        assertEquals(AuthState.SignedOut, manager.authState.value)
    }

    @Test
    fun `clearing the TV is a choice of its own`() = withManager { manager ->
        manager.signOut(clearTv = true)

        coVerify(exactly = 1) { reset.clearAfterSignOut() }
        coVerify { notices.markNuvioExplicitLogout(keepDataOwner = false) }
    }
}
