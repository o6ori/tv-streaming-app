package com.nuvio.tv.ui.screens.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class SignInScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private var page by mutableStateOf(SignInPage())
    private val done = mutableListOf<String>()

    private fun show(first: SignInPage) {
        page = first
        compose.setContent {
            NuvioTheme { SignInContent(page, onNewCode = { done += "code" }, onRestore = { done += "restore" }, onWithoutThisTime = { done += "without" }) }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun `the code and the address are easy to read and to type`() {
        show(SignInPage(code = "ABCD2345", address = "https://o6ori.github.io/tv-streaming-app/"))
        compose.onNodeWithText("ABCD 2345").assertExists()
        compose.onNodeWithText("Or open o6ori.github.io/tv-streaming-app and type this code").assertExists()
        compose.onNodeWithTag(SignInTags.NEW_CODE).assertIsFocused()
        compose.onNodeWithTag(SignInTags.WITHOUT).assertDoesNotExist()
    }

    @Test
    fun `only a server out of reach lets somebody in without signing in`() {
        show(SignInPage(problem = "Wrong code"))
        compose.onNodeWithTag(SignInTags.WITHOUT).assertDoesNotExist()
        page = SignInPage(problem = "No internet connection.", outOfReach = true)
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(SignInTags.WITHOUT).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("without"), done)
    }

    @Test
    fun `while signing in there is nothing left to press`() {
        show(SignInPage(code = "ABCD2345", address = "https://x.example/", finishing = true))
        compose.onNodeWithText("ABCD 2345").assertDoesNotExist()
        compose.onNodeWithTag(SignInTags.NEW_CODE).assertDoesNotExist()
    }
}
