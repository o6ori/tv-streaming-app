package com.nuvio.tv.smoke

import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.components.watchedPosterFade
import com.nuvio.tv.ui.util.seeThrough
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.tv.material3.Text as LibraryText

/** The small parts pages are made of, where many stand on one page: watched posters, days of the calendar, texts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class SeeThroughPartsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun surfacesOf(content: @Composable () -> Unit): Int {
        compose.setContent(content)
        return compose.runOnIdle {
            val view = compose.activity.window.decorView
            // Only what has been drawn has a size to count.
            val node = RenderNode("screen").apply { setPosition(0, 0, view.width, view.height) }
            view.draw(node.beginRecording())
            node.endRecording()
            view.ownSurfaces().size
        }
    }

    /** What the count is worth: it finds the ones the library and Compose make by themselves. */
    @Test
    fun theLibrarysOwnWaysAreCounted() = assertEquals(2, surfacesOf {
        Box(Modifier.alpha(.5f).size(100.dp).background(Color.Red))
        LibraryText("A text")
    })

    @Test
    fun aWatchedPosterTakesNoSurface() = assertEquals(0, surfacesOf {
        Box(Modifier.watchedPosterFade(remember { mutableStateOf(1f) }).size(100.dp).background(Color.Red))
    })

    @Test
    fun whatIsShownSofterTakesNoSurface() = assertEquals(0, surfacesOf {
        Box(Modifier.seeThrough(.45f).size(100.dp).background(Color.Red))
        Text("A text", Modifier.seeThrough(.6f))
    })
}
