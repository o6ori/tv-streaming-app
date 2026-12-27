package com.nuvio.tv.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import com.nuvio.tv.ui.navigation.LocalPageShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LoopWhileShownTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `it moves only while its page can be seen`() {
        rule.mainClock.autoAdvance = false
        val shown = mutableStateOf(false)
        lateinit var place: State<Float>
        fun show(on: Boolean) = rule.runOnUiThread { shown.value = on; Snapshot.sendApplyNotifications() }
        rule.setContent {
            CompositionLocalProvider(LocalPageShown provides shown) { place = rememberLoopWhileShown(-1f, 2f, 1000) }
        }
        rule.mainClock.advanceTimeBy(400)
        assertEquals("a page that is only kept built", -1f, place.value, 0f)

        show(true)
        rule.mainClock.advanceTimeBy(400)
        val on = place.value
        assertTrue("$on", on > -.2f && on < .4f)
        rule.mainClock.advanceTimeBy(1000)
        assertEquals("a round later", on, place.value, .1f)

        show(false)
        rule.mainClock.advanceTimeBy(100)
        val stopped = place.value
        rule.mainClock.advanceTimeBy(400)
        assertEquals("gone out of sight", stopped, place.value, 0f)
    }
}
