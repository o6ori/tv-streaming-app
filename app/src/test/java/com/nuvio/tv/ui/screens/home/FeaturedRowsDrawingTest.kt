package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows and cards must be drawn again after every scroll. Compose drops a change that reaches a derived state while it is
 * still working out another one (SnapshotStateObserver.readingDerivedStates), and a layer that only knows of the scroll
 * through a derived state then stays where it was: seen on a Fire TV Stick as rows standing lower than the frame.
 */
class FeaturedRowsDrawingTest {
    private val rows = LazyListState()
    private val cards = LazyListState()
    private val featured = FeaturedRows(rows, 460.dp, 258.dp, 24.dp, 460f, 120f)
    private val places = FeaturedCards(featured, 1, cards)
    private val redrawn = mutableSetOf<String>()
    private val onChanged: (String) -> Unit = { redrawn += it }

    /** Runs [scroll] just as Compose is busy with another derived state on the page, and says who is drawn again. */
    private fun whileComposeIsBusy(draws: Map<String, () -> Any>, scroll: () -> Unit): Set<String> {
        var other by mutableIntStateOf(0)
        val derived = derivedStateOf { other * 2 }
        var scrolled = false
        val before = Snapshot.registerApplyObserver { _, _ -> if (other == 1 && !scrolled) { scrolled = true; scroll() } }
        val observer = SnapshotStateObserver { it() }
        observer.start()
        try {
            observer.observeReads("elsewhere", onChanged) { derived.value }
            draws.forEach { (who, read) -> observer.observeReads(who, onChanged) { read() } }
            other = 1
            Snapshot.sendApplyNotifications()
            Snapshot.sendApplyNotifications()
            assertTrue(scrolled)
        } finally {
            observer.stop()
            before.dispose()
        }
        return redrawn - "elsewhere"
    }

    @Test
    fun `a row hears of the rows scrolling`() {
        assertEquals(setOf("row"), whileComposeIsBusy(mapOf("row" to { featured.rowShift(1) })) { rows.requestScrollToItem(1) })
        assertEquals(0f, featured.rowShift(1))
    }

    @Test
    fun `a card hears of its row scrolling`() {
        assertEquals(setOf("card"), whileComposeIsBusy(mapOf("card" to { places.alpha(1) })) { cards.requestScrollToItem(1) })
    }

    @Test
    fun `a card hears of its row opening`() {
        cards.requestScrollToItem(1)

        assertEquals(setOf("card"), whileComposeIsBusy(mapOf("card" to { places.alpha(1) })) { rows.requestScrollToItem(1) })
        assertEquals(0f, places.alpha(1))
    }
}
