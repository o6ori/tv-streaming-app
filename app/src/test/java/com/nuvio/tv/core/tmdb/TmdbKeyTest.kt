package com.nuvio.tv.core.tmdb

import android.content.Context
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TmdbKeyTest {
    private val app = RuntimeEnvironment.getApplication()
    private val typed = "0123456789abcdef0123456789abcdef"

    @After fun clear() = TmdbKey.save("")

    @Test
    fun `a typed key is used at once and after a restart, and can be taken away`() = runBlocking {
        TmdbKey.init(app)
        TmdbKey.save(" $typed ")
        assertEquals(typed, TmdbKey.value)
        assertEquals(typed, TmdbKey.values.first())
        TmdbKey.init(app)
        assertEquals(typed, TmdbKey.own)
        TmdbKey.save("")
        assertEquals("", TmdbKey.own)
        assertFalse(app.getSharedPreferences("tmdb_key", Context.MODE_PRIVATE).all.values.contains(typed))
    }

    @Test
    fun `capitals are the same key`() {
        assertTrue(TmdbKey.looksRight(typed.uppercase()))
        TmdbKey.init(app)
        TmdbKey.save(typed.uppercase())
        assertEquals(typed, TmdbKey.value)
    }

    @Test
    fun `the long read access token is not taken for the key`() {
        assertTrue(TmdbKey.looksRight(" $typed\n"))
        assertFalse(TmdbKey.looksRight("eyJhbGciOiJIUzI1NiJ9.abc.def"))
        assertFalse(TmdbKey.looksRight(""))
    }
}
