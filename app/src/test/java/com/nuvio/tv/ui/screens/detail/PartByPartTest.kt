package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.State
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PartByPartTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var due: State<Int>

    private fun row(atOnce: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent { due = rememberPartsDue(atOnce) }
    }

    @Test
    fun `a row gets one card more with each picture, and then all`() {
        row(atOnce = false)
        val seen = List(14) { due.value.also { rule.mainClock.advanceTimeByFrame() } }.distinct()
        assertEquals((1..9).toList() + Int.MAX_VALUE, seen.filter { it != 10 })
    }

    @Test
    fun `a row the remote returns to is whole at once`() {
        row(atOnce = true)
        assertEquals(Int.MAX_VALUE, due.value)
    }
}
