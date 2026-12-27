package com.nuvio.tv.core.di

import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.Postgrest
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UnusedAccountServiceTest {
    private var built = 0

    @Test
    fun `asking who is signed in builds nothing`() {
        val auth = UnusedAccountService.signedOutAuth { built++; mockk() }

        assertTrue(auth.sessionStatus.value is SessionStatus.NotAuthenticated)
        assertNull(auth.currentSessionOrNull())
        assertNull(auth.currentUserOrNull())
        assertNull(auth.currentAccessTokenOrNull())
        assertEquals(setOf(auth), setOf(auth, auth))
        assertEquals(0, built)
    }

    @Test
    fun `anything else goes to the real one, built once`() = runBlocking {
        val real = mockk<Auth>(relaxed = true)
        coEvery { real.loadFromStorage(any()) } coAnswers { delay(5); true }
        val auth = UnusedAccountService.signedOutAuth { built++; real }

        assertTrue(auth.loadFromStorage(false))
        assertTrue(auth.loadFromStorage(true))
        assertEquals(1, built)
    }

    @Test
    fun `a failure arrives as it was thrown`() {
        val postgrest = UnusedAccountService.onFirstUse<Postgrest> { throw IllegalStateException("no url") }

        assertEquals("no url", assertThrows(IllegalStateException::class.java) { postgrest.from("x") }.message)
    }
}
