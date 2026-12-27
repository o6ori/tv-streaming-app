package com.nuvio.tv.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.After
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BuiltInPiecesTest {
    @get:Rule val rule = createComposeRule()

    private val built = mutableListOf<Int>()
    private val shown = mutableStateOf(false)

    @Composable
    private fun Card(at: Int) {
        remember { if (at == 0) countTurns(); Thread.sleep(3); built += at; turns += turn; if (built.size == CARDS) whenWhole(); at }
        Box(Modifier.size(1.dp))
    }

    @Before
    fun nobodyPressesAnything() { RemoteIdle.lastKeyAtMs = -10_000L }

    @After
    fun back() { RemoteIdle.lastKeyAtMs = 0L }

    private var turn = 0
    private val turns = mutableSetOf<Int>()

    private var covers = 0
    private var whenWhole = {}

    private fun page(cover: (@Composable () -> Unit)? = null) = rule.setContent {
        BuiltInPieces(shown.value, Modifier.fillMaxSize(), cover) { Column { repeat(CARDS) { Card(it) } } }
    }

    private fun waitForCards() = rule.waitUntil(10_000) {
        // What goes on after a wait is posted, and waiting alone does not let posted work run.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        built.size == CARDS
    }

    /** Counts how often the screen thread gets to something else meanwhile. */
    private fun countTurns() {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val next = object : Runnable { override fun run() { turn++; if (built.size < CARDS && turn < 10_000) main.post(this) } }
        main.post(next)
    }

    @Test
    fun `out of sight it is built in many small pieces, each part once`() {
        page()
        rule.waitUntil(10_000) { built.size == CARDS }
        rule.waitForIdle()
        assertEquals((0 until CARDS).toList(), built)
        assertTrue("$turns", turns.size >= 2)
        rule.runOnIdle { shown.value = true }
        rule.waitForIdle()
        assertEquals("shown as it was built", CARDS, built.size)
    }

    /** Between two pieces, and between the last one and putting the page together, something it shows changes. */
    @Test
    fun `what it shows may change until it is whole`() {
        val seen = mutableListOf<Int>()
        val value = mutableStateOf(0)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        whenWhole = {
            main.post(object : Runnable {
                override fun run() {
                    value.value++
                    Snapshot.sendApplyNotifications()
                    repeat(4) { rule.mainClock.advanceTimeByFrame() }
                    if (value.value < CHANGES) main.post(this)
                }
            })
        }
        rule.setContent {
            BuiltInPieces(shown.value, Modifier.fillMaxSize()) {
                Column {
                    Reads(value, seen)
                    repeat(CARDS) { Card(it) }
                }
            }
        }
        rule.waitUntil(10_000) { built.size == CARDS }
        rule.waitForIdle()
        rule.runOnIdle { shown.value = true }
        rule.waitForIdle()
        assertEquals(CHANGES, seen.last())
        assertEquals((0 until CARDS).toList(), built)
    }

    @Composable
    private fun Reads(value: androidx.compose.runtime.State<Int>, seen: MutableList<Int>) { seen += value.value }

    @Test
    fun `on screen it is built at once`() {
        shown.value = true
        page()
        rule.waitForIdle()
        assertEquals(CARDS, built.size)
        assertEquals("$turns", 1, turns.size)
    }

    @Test
    fun `with a cover, that is shown at once and the page is built behind it`() {
        shown.value = true
        page { Box(Modifier.size(1.dp)); remember { covers++; assertTrue("$built", built.isEmpty()) } }
        assertEquals(1, covers)
        rule.waitUntil(10_000) { built.size == CARDS }
        rule.waitForIdle()
        assertTrue("$turns", turns.size >= 2)
    }

    @Test
    fun `it is not built before it knows what to show, but does not wait for ever`() {
        shown.value = true
        val details = mutableStateOf(false)
        var waits = true
        rule.setContent {
            BuiltInPieces(shown.value, Modifier.fillMaxSize(), {}, { snapshotFlow { details.value }.first { it } }) {
                Column { waits = !details.value; repeat(CARDS) { Card(it) } }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
        assertTrue("$built", built.isEmpty())
        rule.runOnUiThread { details.value = true; Snapshot.sendApplyNotifications() }
        rule.mainClock.autoAdvance = true
        waitForCards()
        assertFalse(waits)
    }

    @Test
    fun `what it waits for may never come`() {
        shown.value = true
        rule.setContent {
            BuiltInPieces(shown.value, Modifier.fillMaxSize(), {}, { awaitCancellation() }) { Column { repeat(CARDS) { Card(it) } } }
        }
        waitForCards()
    }

    @Test
    fun `shown while it is being built, the rest comes at once`() {
        RemoteIdle.lastKeyAtMs = Long.MAX_VALUE / 2
        rule.mainClock.autoAdvance = false
        page()
        assertTrue("a press goes first", built.size < CARDS)
        rule.runOnUiThread { shown.value = true; Snapshot.sendApplyNotifications() }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        assertEquals((0 until CARDS).toList(), built)
    }

    private companion object { const val CARDS = 40; const val CHANGES = 20 }
}
