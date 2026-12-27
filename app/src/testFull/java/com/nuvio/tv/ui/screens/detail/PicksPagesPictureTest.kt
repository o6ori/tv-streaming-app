package com.nuvio.tv.ui.screens.detail

import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.scout.DiscoverDeck.Stage
import com.nuvio.tv.core.scout.ScoutPickDetail
import com.nuvio.tv.core.scout.ask.AskNeedsOk
import com.nuvio.tv.core.scout.ask.AskProvider
import com.nuvio.tv.core.scout.ask.AskTaste
import com.nuvio.tv.core.scout.ask.buildAskPrompt
import com.nuvio.tv.domain.model.DeviceUiPreferences
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.V2AppearancePreferences
import com.nuvio.tv.smoke.ownSurfaces
import com.nuvio.tv.smoke.savePicture
import com.nuvio.tv.ui.screens.scout.OneAtATimeCard
import com.nuvio.tv.ui.screens.scout.OneAtATimePage
import com.nuvio.tv.ui.screens.scout.ScoutShownPick
import com.nuvio.tv.ui.screens.scout.ask.AskConsentDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.appearance.ResolvedAppearance
import com.nuvio.tv.ui.v2.scale.UiScaleDecision
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** Draws the personal picks' own pages and presses the remote on them. */
@RunWith(RobolectricTestRunner::class)
class PicksPagesPictureTest {
    private lateinit var activity: ComponentActivity
    private val pressed = ArrayList<String>()

    private fun show(content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        activity.setContent {
            NuvioTheme(presentation = ResolvedAppearance(DeviceUiPreferences(), V2AppearancePreferences(), UiScaleDecision(100, "test"), playbackActive = false)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0D0D0D))) { content() }
            }
        }
        settle()
    }

    private fun settle(steps: Int = 24) = repeat(steps) {
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        Thread.sleep(10)
    }

    private fun picture(name: String) = activity.window.decorView.savePicture("picks-$name")

    private fun press(vararg keys: Int) = keys.forEach { key ->
        val popUp = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            if (popUp != null) popUp.dispatchKeyEvent(KeyEvent(action, key)) else activity.dispatchKeyEvent(KeyEvent(action, key))
        }
        settle()
    }

    private fun card(id: Int, name: String) = OneAtATimeCard(
        ScoutShownPick(
            ScoutPick(id, tv = false, name = name, overview = "Two engineers build something in a garage that does more than they meant it to. ".repeat(4), released = "2004-10-08", rating = 7.1f, seedName = "Coherence"),
            ScoutPickDetail(minutes = 77)
        )
    )

    @Test
    fun `one title at a time keeps the remote on the same answer`() {
        var card by mutableStateOf<OneAtATimeCard?>(card(1, "Primer"))
        var stage by mutableStateOf(Stage.SHOWING)
        var canUndo by mutableStateOf(false)
        show {
            OneAtATimePage(card, stage, null, canUndo, setOf("Coherence"), { pressed += "save" }, { pressed += "skip" }, { pressed += "seen" },
                { pressed += "undo" }, { pressed += "retry" }, { pressed += "details" })
        }
        picture("one")
        assertEquals(0, activity.window.decorView.ownSurfaces().size)
        press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        card = card(2, "Dark")
        canUndo = true
        settle()
        press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("save", "skip", "skip", "seen"), pressed)

        card = null
        stage = Stage.EMPTY
        settle()
        picture("one-empty")
        val undo = android.graphics.BitmapFactory.decodeFile("build/pictures/picks-one-empty.png")
        val dark = (140..300).sumOf { x -> (940..985).count { y -> android.graphics.Color.luminance(undo.getPixel(x, y)) < .1f } }
        assertTrue("the only button left can be read: $dark", dark > 100)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        stage = Stage.UNREACHABLE
        settle()
        picture("one-offline")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("undo", "retry"), pressed.takeLast(2))
    }

    @Test
    fun `the words are shown before they are sent, and Back sends nothing`() {
        val answers = ArrayList<Boolean>()
        val prompt = buildAskPrompt("A series with a big twist", AskTaste(likedTitles = List(30) { "Title number $it" }), "English", LocalDate.of(2026, 12, 26))
        var open by mutableStateOf(true)
        show { if (open) AskConsentDialog(AskNeedsOk(AskProvider.CLAUDE, prompt)) { answers += it; open = false } }
        checkNotNull(ShadowDialog.getLatestDialog()?.window).decorView.savePicture("picks-consent")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        checkNotNull(ShadowDialog.getLatestDialog()?.window).decorView.savePicture("picks-consent-end")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        open = true
        settle()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(true, false), answers)
    }
}
