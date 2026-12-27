package com.nuvio.tv.ui.screens.player

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.player.SleepTimer
import com.nuvio.tv.core.player.SleepTimerChoice
import com.nuvio.tv.domain.model.DeviceUiPreferences
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.domain.model.V2AppearancePreferences
import com.nuvio.tv.smoke.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.appearance.ResolvedAppearance
import com.nuvio.tv.ui.v2.scale.UiScaleDecision
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Draws the player's panels in the app's own look, over a bright picture, and presses the remote on them. */
@RunWith(RobolectricTestRunner::class)
class PlayerPanelsPictureTest {
    private lateinit var activity: ComponentActivity

    private fun show(name: String, content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val look = V2AppearancePreferences()
        activity.setContent {
            NuvioTheme(presentation = ResolvedAppearance(DeviceUiPreferences(), look, UiScaleDecision(100, "test"), playbackActive = true)) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF7DB6E8), Color(0xFFE8B27D), Color(0xFF3E6B3A))))) {
                    content()
                }
            }
        }
        settle()
        activity.window.decorView.savePicture("player-$name")
    }

    private fun settle() = repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS) }

    private fun press(key: Int) {
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        settle()
    }

    @Test fun `the sleep timer opens on the running choice and takes a new one`() {
        val timer = SleepTimer { 0L }.apply { set(SleepTimerChoice.MIN_30) }
        val chosen = mutableListOf<SleepTimerChoice>()
        show("sleep-timer") { SleepTimerPanel(chosen::add, onDismiss = {}, timer = timer) }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(SleepTimerChoice.MIN_45), chosen)
    }

    @Test fun `the sync test moves the sound with Left and Right and saves with OK`() {
        val steps = mutableListOf<Boolean>()
        var saved = 0
        show("sync-test") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                SyncTestPanel(75, onStep = { steps.add(it) }, onSave = { saved++ }, modifier = Modifier.padding(bottom = 40.dp))
            }
        }
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(false, true), steps)
        assertEquals(1, saved)
    }

    private val tracks = listOf("English", "French", "Spanish").mapIndexed { i, name ->
        TrackInfo(index = i, name = name, language = name.take(2).lowercase(), isSelected = i == 0)
    }

    @Test fun `audio, subtitles and subtitle style`() {
        show("audio") {
            AudioSelectionOverlay(
                visible = true, tracks = tracks, selectedIndex = 0, audioDelayMs = 0, audioDelayClass = null,
                audioAmplificationDb = 0, isAmplificationAvailable = true, nightMode = com.nuvio.tv.data.local.NightModeLevel.OFF,
                nightScheduleUntilMinute = null, centerMixLevelDb = 0, isCenterMixAvailable = true,
                dialogueBoostState = DialogueBoostState.entries.first(), persistAmplification = false,
                onTrackSelected = {}, onAudioDelayChange = {}, onAmplificationChange = {}, onNightModeChange = {},
                onCenterMixLevelChange = {}, onPersistAmplificationChange = {}, onDismiss = {}
            )
        }
        show("subtitles") {
            SubtitleSelectionOverlay(
                visible = true, internalTracks = tracks, selectedInternalIndex = 0, addonSubtitles = emptyList(),
                selectedAddonSubtitle = null, subtitleStyle = SubtitleStyleSettings(), subtitleDelayMs = 0,
                installedSubtitleAddonOrder = emptyList(), isLoadingAddons = false, onInternalTrackSelected = {},
                onAddonSubtitleSelected = {}, onDisableSubtitles = {}, onEvent = {}, onDismiss = {}
            )
        }
        show("subtitle-style") { SubtitleStyleSidePanel(SubtitleStyleSettings(), onEvent = {}) }
        show("chapters") {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                ChaptersSidePanel((1..6).map { PlayerChapter(number = it, startMs = it * 300_000L, title = "Part $it") }, 700_000L, null, {}, {})
            }
        }
    }
}
