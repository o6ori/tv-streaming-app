package com.nuvio.tv.core.performance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompileOnceTest {
    @Test fun onceForEveryInstall() {
        assertTrue(CompileOnce.isDue(doneFor = 0L, install = 5L, tries = 0))
        assertFalse(CompileOnce.isDue(doneFor = 5L, install = 5L, tries = 1))
        assertTrue(CompileOnce.isDue(doneFor = 5L, install = 9L, tries = 0))
        assertFalse("a box that refuses is left alone", CompileOnce.isDue(doneFor = 0L, install = 5L, tries = 3))
    }

    @Test fun onlyWhileNobodyIsWaiting() {
        assertFalse("a film plays", CompileOnce.isRightMoment(restedMs = 1_000_000L, busy = true, onScreen = false))
        assertFalse("someone browses", CompileOnce.isRightMoment(restedMs = 2_000L, busy = false, onScreen = true))
        assertTrue("the remote rests", CompileOnce.isRightMoment(restedMs = CompileOnce.REST_MS, busy = false, onScreen = true))
        assertTrue("the app is closed", CompileOnce.isRightMoment(restedMs = 0L, busy = false, onScreen = false))
    }
}
