package com.nuvio.tv.ui.screens.home

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VerticalRowGlideTest {
    @Test fun outsideAMoveTheListScrollsItself() {
        assertEquals(120f, VerticalRowGlide().leaveToList(120f), 0f)
    }

    @Test fun aMoveGlidesTheRowsByTheDistanceTheFocusedCardAskedFor() = runTest {
        val glide = VerticalRowGlide()
        val scrolled = mutableListOf<Float>()
        val moved = glide.move(
            focus = { assertEquals(0f, glide.leaveToList(240f), 0f); true },
            nextFrame = {},
            scroll = { scrolled += it; assertEquals(0f, glide.leaveToList(100f), 0f) }
        )
        assertTrue(moved)
        assertEquals(listOf(240f), scrolled)
        assertEquals(5f, glide.leaveToList(5f), 0f)
    }

    @Test fun theDistanceMayArriveAFewFramesAfterFocus() = runTest {
        val glide = VerticalRowGlide()
        var frames = 0
        val scrolled = mutableListOf<Float>()
        glide.move(focus = { true }, nextFrame = { if (++frames == 2) glide.leaveToList(-80f) }, scroll = { scrolled += it })
        assertEquals(listOf(-80f), scrolled)
    }

    @Test fun aRowAlreadyInPlaceDoesNotGlide() = runTest {
        val scrolled = mutableListOf<Float>()
        VerticalRowGlide().move(focus = { true }, nextFrame = {}, scroll = { scrolled += it })
        assertTrue(scrolled.isEmpty())
    }

    @Test fun focusThatWasRefusedEndsTheMove() = runTest {
        val glide = VerticalRowGlide()
        assertFalse(glide.move(focus = { false }, nextFrame = {}, scroll = { error("no glide") }))
        assertEquals(3f, glide.leaveToList(3f), 0f)
    }

    @Test fun aPressCutShortByTheNextDoesNotEndTheNextOnesMove() = runTest {
        val glide = VerticalRowGlide()
        val hold = CompletableDeferred<Unit>()
        val first = launch { glide.move({ glide.leaveToList(10f); true }, {}, { hold.await() }) }
        runCurrent()
        val second = launch { glide.move({ glide.leaveToList(20f); true }, {}, { hold.await() }) }
        runCurrent()
        first.cancel()
        runCurrent()
        assertEquals(0f, glide.leaveToList(30f), 0f)
        hold.complete(Unit)
        second.join()
        assertEquals(30f, glide.leaveToList(30f), 0f)
    }
}
