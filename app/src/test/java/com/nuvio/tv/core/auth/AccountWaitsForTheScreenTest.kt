package com.nuvio.tv.core.auth

import com.nuvio.tv.core.sync.AccountPendingChanges
import com.nuvio.tv.core.util.AppUiStarted
import com.nuvio.tv.domain.model.ServerConfiguration
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Test

/** Building the account client competes with the first screen, so a TV that was signed in does it afterwards. */
class AccountWaitsForTheScreenTest {
    private val auth = mockk<Auth>(relaxed = true).also {
        every { it.sessionStatus } returns MutableStateFlow<SessionStatus>(SessionStatus.Initializing)
    }

    private fun manager(signedInBefore: String?): AuthManager {
        val config = mockk<ServerConfiguration>(relaxed = true)
        every { config.isCustom } returns false
        val changes = mockk<AccountPendingChanges>(relaxed = true)
        every { changes.lastAccount } returns signedInBefore
        return AuthManager(
            auth, mockk(relaxed = true), OkHttpClient(), OkHttpClient(), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), config, dagger.Lazy { SignOutSafetyCopy {} }, changes
        )
    }

    private suspend fun AuthManager.close() {
        val scope = javaClass.getDeclaredField("scope").apply { isAccessible = true }.get(this) as CoroutineScope
        scope.coroutineContext[Job]!!.cancelAndJoin()
    }

    @Test
    fun `a TV that was signed in asks for its account after the first screen`() = runBlocking {
        val manager = manager("somebody")
        try {
            AppUiStarted.mark()
            Thread.sleep(1500)
            verify(exactly = 0) { auth.sessionStatus }
            verify(timeout = 8000) { auth.sessionStatus }
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a TV nobody signed in to asks at once, because its sign-in page waits for the answer`() = runBlocking {
        val manager = manager(null)
        try {
            verify(timeout = 1500) { auth.sessionStatus }
        } finally {
            manager.close()
        }
    }
}
