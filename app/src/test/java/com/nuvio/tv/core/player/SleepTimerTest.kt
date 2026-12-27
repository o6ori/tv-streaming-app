package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private var now = 1_000_000L
    private val timer = SleepTimer { now }

    @Test fun `off by default`() {
        assertEquals(SleepTimerChoice.OFF, timer.state.value.choice)
        assertEquals(SleepTimerPhase.Idle, timer.phase())
        assertFalse(timer.stopsAtEnd)
    }

    @Test fun `counts down, warns for the last 30 seconds, then is due`() {
        timer.set(SleepTimerChoice.MIN_15)
        assertEquals(SleepTimerPhase.Running(15 * 60), timer.phase())
        now += 15 * 60_000L - 30_000L
        assertEquals(SleepTimerPhase.Warning(30), timer.phase())
        now += 29_500L
        assertEquals(SleepTimerPhase.Warning(1), timer.phase())
        now += 500L
        assertEquals(SleepTimerPhase.Due, timer.phase())
    }

    @Test fun `choosing again starts over and off stops it`() {
        timer.set(SleepTimerChoice.MIN_15)
        now += 10 * 60_000L
        timer.set(SleepTimerChoice.MIN_30)
        assertEquals(SleepTimerPhase.Running(30 * 60), timer.phase())
        timer.set(SleepTimerChoice.OFF)
        assertEquals(SleepTimerPhase.Idle, timer.phase())
    }

    @Test fun `end of video never runs out on the clock`() {
        timer.set(SleepTimerChoice.END_OF_VIDEO)
        now += 10 * 60 * 60_000L
        assertTrue(timer.stopsAtEnd)
        assertEquals(SleepTimerPhase.Idle, timer.phase())
    }

    @Test fun `a timer that ran out while nothing played does not stop the next film`() {
        timer.set(SleepTimerChoice.MIN_15)
        now += 16 * 60_000L
        timer.onPlayerOpened()
        assertEquals(SleepTimerChoice.OFF, timer.state.value.choice)
    }

    @Test fun `a running timer carries over to the next film`() {
        timer.set(SleepTimerChoice.MIN_45)
        now += 5 * 60_000L
        timer.onPlayerOpened()
        assertEquals(SleepTimerPhase.Running(40 * 60), timer.phase())
    }

    @Test fun `end of video belongs to the player it was chosen in`() {
        timer.set(SleepTimerChoice.END_OF_VIDEO)
        timer.onPlayerOpened()
        assertFalse(timer.stopsAtEnd)
    }

    @Test fun `minutes left round up`() {
        assertEquals(1, sleepTimerMinutesLeft(1))
        assertEquals(1, sleepTimerMinutesLeft(60))
        assertEquals(2, sleepTimerMinutesLeft(61))
    }
}
