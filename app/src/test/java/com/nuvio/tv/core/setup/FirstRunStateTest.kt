package com.nuvio.tv.core.setup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FirstRunStateTest {
    @get:Rule val temp = TemporaryFolder()

    private fun state(
        status: FirstRunStatus = FirstRunStatus.RUNNING,
        done: Set<FirstRunStep> = emptySet(),
        skipped: Set<FirstRunStep> = emptySet(),
        facts: FirstRunFacts = FirstRunFacts()
    ) = FirstRunState(FirstRunProgress(status, done, skipped), facts)

    @Test
    fun `it goes on at the first step nobody has dealt with`() {
        assertEquals(FirstRunStep.PHONE, state().next)
        assertEquals(FirstRunStep.SERVICE, state(skipped = setOf(FirstRunStep.PHONE)).next)
        assertEquals(FirstRunStep.TV, state(done = setOf(FirstRunStep.PHONE), facts = FirstRunFacts(service = true, addon = true)).next)
        assertEquals(FirstRunStep.ADDON, state(skipped = setOf(FirstRunStep.PHONE, FirstRunStep.SERVICE)).next)
        assertNull(state(skipped = FirstRunStep.entries.toSet()).next)
    }

    @Test
    fun `a skipped step that got done anyway counts as done`() {
        val marks = state(skipped = setOf(FirstRunStep.ADDON), facts = FirstRunFacts(addon = true)).marks
        assertEquals(FirstRunMark.DONE, marks[FirstRunStep.ADDON])
    }

    @Test
    fun `looking at the phone's code is not a step done`() {
        // Seen on the stick: Back from the code gave a tick, and the list then had nothing left to open.
        val opened = setOf(FirstRunStep.PHONE)
        assertEquals(FirstRunMark.OPEN, state(done = opened).marks[FirstRunStep.PHONE])
        assertEquals(FirstRunMark.DONE, state(done = opened, facts = FirstRunFacts(service = true)).marks[FirstRunStep.PHONE])
        assertEquals(FirstRunMark.OPEN, state(facts = FirstRunFacts(service = true)).marks[FirstRunStep.PHONE])
    }

    @Test
    fun `the bar names what is missing, not the ways to do it`() {
        assertEquals(listOf(FirstRunStep.SERVICE, FirstRunStep.ADDON), state(done = setOf(FirstRunStep.TV), skipped = FirstRunStep.entries.toSet()).left)
    }

    @Test
    fun `playing counts once something was played`() {
        assertEquals(FirstRunMark.OPEN, state(done = setOf(FirstRunStep.PLAY)).marks[FirstRunStep.PLAY])
        assertEquals(FirstRunMark.DONE, state(facts = FirstRunFacts(played = true)).marks[FirstRunStep.PLAY])
    }

    @Test
    fun `Home keeps the list until an addon can play`() {
        assertTrue(state(FirstRunStatus.LATER).waitsOnHome)
        assertTrue(state(FirstRunStatus.LATER, facts = FirstRunFacts(service = true, played = true)).waitsOnHome)
        assertFalse(state(FirstRunStatus.LATER, facts = FirstRunFacts(addon = true)).waitsOnHome)
        assertFalse(state(FirstRunStatus.OVER).waitsOnHome)
        assertFalse(state(FirstRunStatus.RUNNING).waitsOnHome)
    }

    @Test
    fun `settings from an earlier start mean the app was in use`() {
        val start = 1_700_000_000_000L
        val stores = temp.newFolder("files", "datastore")
        assertFalse(InstallAge.usedBefore(temp.root, start))
        val own = File(stores, "theme.preferences_pb").apply { writeText("x"); setLastModified(start + 500) }
        assertFalse(InstallAge.usedBefore(temp.root, start))
        own.setLastModified(start - 60_000)
        assertTrue(InstallAge.usedBefore(temp.root, start))
    }
}
