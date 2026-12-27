package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RowsMotionTest {
    private val moving = mutableStateOf(false)
    private val news = MutableStateFlow("a")
    private val shown = mutableListOf<String>()

    private fun TestScope.watch() {
        backgroundScope.launch { news.onceStill { moving.value }.collect { shown += it } }
        runCurrent()
    }

    private fun TestScope.move(on: Boolean) {
        moving.value = on
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun `news shows at once while the rows stand still`() = runTest {
        watch()
        news.value = "b"
        runCurrent()

        assertEquals(listOf("a", "b"), shown)
    }

    @Test
    fun `news waits for the rows, and only the newest is shown`() = runTest {
        watch()
        move(true)
        news.value = "b"
        runCurrent()
        news.value = "c"
        runCurrent()
        assertEquals(listOf("a"), shown)

        move(false)
        advanceTimeBy(ROWS_REST_MS + 1)

        assertEquals(listOf("a", "c"), shown)
    }

    @Test
    fun `the short pauses of someone walking along a row are no rest`() = runTest {
        watch()
        move(true)
        news.value = "b"
        runCurrent()
        repeat(3) {
            move(false)
            advanceTimeBy(ROWS_REST_MS / 2)
            move(true)
            advanceTimeBy(100)
        }
        assertEquals(listOf("a"), shown)

        move(false)
        advanceTimeBy(ROWS_REST_MS + 1)

        assertEquals(listOf("a", "b"), shown)
    }

    @Test
    fun `rows that never seem to stop do not hold news for ever`() = runTest {
        watch()
        move(true)
        news.value = "b"
        advanceTimeBy(ROWS_MOTION_MAX_MS + 1)

        assertEquals(listOf("a", "b"), shown)
    }
}
