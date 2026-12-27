package com.nuvio.tv.ui.screens.party

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nuvio.tv.core.party.PartyFingerprint
import com.nuvio.tv.core.party.PartyRole
import com.nuvio.tv.core.party.PartyState
import com.nuvio.tv.core.party.PartyStatus
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.stream.partyMatchLabel
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a guest hears about the copy they are watching. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PartyLengthNoticeTest {
    @get:Rule
    val compose = createComposeRule()

    private val guest = PartyState(status = PartyStatus.ACTIVE, role = PartyRole.GUEST)
    private var state by mutableStateOf(guest)
    private val notice = "Your copy is 3.0 s longer than the host's. The party may drift."

    @Test
    fun `another length is said once`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { rememberLengthNotice(state, playing = "tt1")?.let { Text(it) } } }
        fun after(ms: Long) = compose.mainClock.advanceTimeBy(ms)
        after(100)
        compose.onNodeWithText(notice).assertDoesNotExist()
        state = guest.copy(durationMismatchMs = 3_000)
        after(500)
        compose.onNodeWithText(notice).assertExists()
        after(10_000)
        compose.onNodeWithText(notice).assertDoesNotExist()
        state = guest
        after(500)
        state = guest.copy(durationMismatchMs = 3_000)
        after(500)
        compose.onNodeWithText(notice).assertDoesNotExist()
    }

    @Test
    fun `a source that is not the host's says so`() {
        val host = PartyFingerprint(infoHash = "aa".repeat(20), fileIdx = 0)
        val other = Stream(
            name = "1080p", title = null, description = null, url = null, ytId = null, infoHash = "bb".repeat(20), fileIdx = 0,
            externalUrl = null, behaviorHints = null, addonName = "Addon", addonLogo = null,
        )
        compose.setContent { NuvioTheme { Text(partyMatchLabel(host, other).orEmpty()) } }
        compose.onNodeWithText("Different copy from the host").assertExists()
    }
}
