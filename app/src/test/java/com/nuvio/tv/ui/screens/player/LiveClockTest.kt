package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class LiveClockTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `live says so instead of when it ends`() {
        var live by mutableStateOf(true)
        var behind by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { PlayerClockOverlay(20_000, 20_000, 1f, live, behind) } }
        compose.onNodeWithText("Live").assertExists()
        compose.onNodeWithText("Ends at", substring = true).assertDoesNotExist()
        behind = true
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Behind live").assertExists()
        live = false
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Ends at", substring = true).assertExists()
    }
}
