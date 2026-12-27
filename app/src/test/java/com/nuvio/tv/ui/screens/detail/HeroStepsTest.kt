package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HeroStepsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `the hero comes in steps, one picture each, and is whole at once when it scrolls back`() {
        rule.mainClock.autoAdvance = false
        val shown = mutableStateOf(true)
        val seen = mutableListOf<Int>()
        fun show(on: Boolean) = rule.runOnUiThread { shown.value = on; Snapshot.sendApplyNotifications() }
        rule.setContent {
            val holder = rememberSaveableStateHolder()
            if (shown.value) holder.SaveableStateProvider("hero") {
                val step: State<Int> = rememberHeroSteps("tt1")
                if (seen.lastOrNull() != step.value) seen += step.value
            }
        }
        repeat(6) { rule.mainClock.advanceTimeByFrame() }
        assertEquals(listOf(HeroStep.PLAY, HeroStep.BUTTONS, HeroStep.TEXT), seen)

        show(false)
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        seen.clear()
        show(true)
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        assertEquals(listOf(HeroStep.TEXT), seen)
    }
}
