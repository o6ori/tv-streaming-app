package com.nuvio.tv.core.scout

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ScoutRestsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun rests() = ScoutRests { File(folder.root, "scout") }

    @Test
    fun `a rest is kept per profile, over a restart, until it is taken away`() = runTest {
        rests().set(1, "movie:5", 1_000L, now = 1_000L)
        assertEquals(mapOf("movie:5" to 1_000L), rests().of(1))
        assertEquals(emptyMap<String, Long>(), rests().of(2))
        rests().set(1, "movie:5", null, now = 2_000L)
        assertEquals(emptyMap<String, Long>(), rests().of(1))
    }

    @Test
    fun `rests that are over are dropped`() = runTest {
        val rests = rests()
        rests.set(1, "movie:5", 0L, now = 0L)
        rests.set(1, "tv:6", DISCOVER_REST_MS, now = DISCOVER_REST_MS)
        assertEquals(setOf("tv:6"), rests.of(1).keys)
    }

    @Test
    fun `a broken file counts as no rests`() = runTest {
        File(folder.root, "scout").mkdirs()
        File(folder.root, "scout/rests_1.json").writeText("{oops")
        assertEquals(emptyMap<String, Long>(), rests().of(1))
    }
}
