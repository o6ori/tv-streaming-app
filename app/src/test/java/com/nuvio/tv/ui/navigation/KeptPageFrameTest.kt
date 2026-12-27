package com.nuvio.tv.ui.navigation

import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class KeptPageFrameTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val kept = KeptPages()
    private val drawn = mutableMapOf<String, Int>()
    private var focused: String? = null
    private lateinit var focus: FocusManager
    private val requesters = mutableMapOf<String, FocusRequester>()

    @Composable
    private fun Page(name: String, columns: Int) {
        Column {
            repeat(2) { row ->
                Row {
                    repeat(columns) { column ->
                        val card = "$name-$row-$column"
                        Box(
                            Modifier
                                .graphicsLayer { shadowElevation = 0f }
                                .drawBehind { drawn[card] = (drawn[card] ?: 0) + 1 }
                                .focusRequester(requesters.getOrPut(card) { FocusRequester() })
                                .onFocusChanged { if (it.isFocused) focused = card }
                                .focusable()
                                .size(100.dp)
                        )
                    }
                }
            }
        }
    }

    private fun show() = compose.setContent {
        focus = LocalFocusManager.current
        Box(Modifier.fillMaxSize()) {
            // Movies is the wider one: to the right of Home's last card there is something of it.
            kept.pages.forEach { page -> KeptPageFrame(kept, page, false) { Page(page.key, if (page.key == "home") 2 else 5) } }
        }
    }

    private fun draw() {
        compose.waitForIdle()
        // As a screen does it: what is recorded once is shown again without asking.
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val node = RenderNode("screen").apply { setPosition(0, 0, view.width, view.height) }
            view.draw(node.beginRecording())
            node.endRecording()
        }
    }

    @Test
    fun `a page shown again is not drawn from the start`() {
        val home = Any()
        val page = kept.arrive("home", home)
        show()
        draw()
        val before = drawn.getValue("home-0-0")
        assertTrue(before > 0)
        compose.runOnIdle { kept.arrive("movies", Any()); kept.leave(page, home) }
        draw()
        compose.runOnIdle { kept.arrive("home", home) }
        draw()
        assertEquals(before, drawn["home-0-0"])
    }

    @Test
    fun `the remote never lands on a page out of sight`() {
        val home = Any()
        val movies = Any()
        kept.arrive("home", home)
        show()
        draw()
        compose.runOnIdle { val page = kept.arrive("movies", movies); kept.leave(page, movies) }
        draw()
        compose.runOnIdle { requesters.getValue("home-0-1").requestFocus() }
        assertEquals("home-0-1", focused)
        FocusDirection.run { listOf(Right, Up, Down, Right, Down, Left, Left, Up, Up, Left) }.forEach { way ->
            compose.runOnIdle { focus.moveFocus(way) }
            compose.waitForIdle()
            assertTrue("$focused", focused!!.startsWith("home"))
        }
        assertEquals("home-0-0", focused)
    }
}
