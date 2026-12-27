package com.nuvio.tv.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.tv.material3.Text as LibraryText

/** Pages were written for the TV library's text: the app's own must take the same room and the same colour. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class TextTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val words = "Two men walk through a vast machine that only one of them believes in."

    private fun show(content: @Composable () -> Unit) {
        compose.setContent(content)
        compose.waitForIdle()
    }

    @Test
    fun aTextTakesTheRoomTheLibrarysTakes() {
        val own = mutableMapOf<String, IntSize>()
        val library = mutableMapOf<String, IntSize>()
        val style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.3.sp)
        val marked = buildAnnotatedString { append(words) }
        show {
            Column(Modifier.widthIn(max = 300.dp)) {
                Text(words, Modifier.onSizeChanged { own["plain"] = it })
                LibraryText(words, Modifier.onSizeChanged { library["plain"] = it })
                Text(words, Modifier.onSizeChanged { own["style"] = it }, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
                LibraryText(words, Modifier.onSizeChanged { library["style"] = it }, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(words, Modifier.onSizeChanged { own["own"] = it }, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center)
                LibraryText(words, Modifier.onSizeChanged { library["own"] = it }, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp, letterSpacing = 1.sp, textAlign = TextAlign.Center)
                Text("short", Modifier.onSizeChanged { own["lines"] = it }, minLines = 3)
                LibraryText("short", Modifier.onSizeChanged { library["lines"] = it }, minLines = 3)
                Text(marked, Modifier.onSizeChanged { own["marked"] = it }, style = style, softWrap = false)
                LibraryText(marked, Modifier.onSizeChanged { library["marked"] = it }, style = style, softWrap = false)
            }
        }
        assertEquals(5, library.size)
        assertEquals(library, own)
    }

    @Test
    fun aTextTakesTheColourAroundItUnlessItHasItsOwn() {
        val colours = mutableMapOf<String, Color>()
        fun into(name: String): (TextLayoutResult) -> Unit = { colours[name] = it.layoutInput.style.color }
        show {
            CompositionLocalProvider(LocalContentColor provides Color.Green) {
                Column {
                    Text(words, onTextLayout = into("around"))
                    Text(words, onTextLayout = into("style"), style = TextStyle(color = Color.Red))
                    Text(words, color = Color.Blue, onTextLayout = into("own"), style = TextStyle(color = Color.Red))
                }
            }
        }
        assertEquals(mapOf("around" to Color.Green, "style" to Color.Red, "own" to Color.Blue), colours.toMap())
    }

    @Test
    fun wordsAreLaidOutOnAThreadOfTheirOwnUnlessSwitchedOff() {
        assertNull(TextAhead.of("0"))
        val executor = TextAhead.of("")
        assertNotNull(executor)
        val done = CountDownLatch(1)
        var thread: Thread? = null
        executor!!.execute { thread = Thread.currentThread(); done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals("text-ahead", thread!!.name)
        assertTrue(thread!!.isDaemon)
    }
}
