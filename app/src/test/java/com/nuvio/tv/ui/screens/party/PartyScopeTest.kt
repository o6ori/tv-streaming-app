package com.nuvio.tv.ui.screens.party

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsNode
import com.nuvio.tv.core.party.PartyFriend
import com.nuvio.tv.core.party.PartyState
import com.nuvio.tv.core.party.PartyStatus
import com.nuvio.tv.core.party.PartyTransportProblem
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coVerify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the watch party shows and whom it calls, before anyone is in a party. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class PartyScopeTest {
    @get:Rule
    val compose = createComposeRule()

    private val box = PartyBox()
    private val context get() = box.context
    private val friends get() = box.friends
    private val nuvio get() = box.nuvio
    private val called get() = box.called

    private fun runtime() = box.runtime()
    private fun pass(seconds: Int) = box.pass(seconds)

    private fun texts(from: SemanticsNodeInteractionsProvider): List<String> {
        fun SemanticsNode.all(): List<String> =
            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + children.flatMap { it.all() }
        return from.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.all() }
    }

    private fun assertOwnNamesOnly(shown: List<String>) {
        assertTrue("nothing was drawn", shown.isNotEmpty())
        assertEquals(emptyList<String>(), shown.filter { Regex("Nuvio|\\bArc\\b").containsMatchIn(it) })
    }

    @Test
    fun `without a party or a friend nobody is called`() {
        val runtime = runtime()
        runtime.setAppVisible(true)
        pass(20)
        assertEquals(emptyList<String>(), called.toList())
    }

    @Test
    fun `starting a party calls the relays`() {
        val runtime = runtime()
        runtime.startParty()
        // Making the room's key takes a moment on the relay thread.
        repeat(100) { if (called.isEmpty()) pass(1) }
        assertTrue(called.isNotEmpty())
        runtime.session.leaveParty()
    }

    @Test
    fun `a friend is listened for only while the app is open`() {
        friends.identity(1, create = true)
        friends.put(1, PartyFriend(key = "ab".repeat(32), name = "Alex", addedAt = 1))
        val runtime = runtime()
        pass(3)
        assertEquals(emptyList<String>(), called.toList())
        runtime.setAppVisible(true)
        pass(3)
        assertTrue(called.isNotEmpty())
        runtime.setAppVisible(false)
    }

    @Test
    fun `a party never runs through the Nuvio server, whatever was saved before`() {
        context.getSharedPreferences("watch_party", Context.MODE_PRIVATE).edit().putBoolean("with_nuvio_apps", true).commit()
        val runtime = runtime()
        assertFalse(runtime.withNuvioApps.value)
        runtime.setWithNuvioApps(true)
        assertFalse(runtime.withNuvioApps.value)
        runtime.startParty(withNuvio = true)
        pass(1)
        assertTrue(runtime.session.state.value.isActive)
        assertFalse(runtime.state.value.withNuvioApps)
        coVerify(exactly = 0) { nuvio.create(any()) }
        runtime.session.leaveParty()
    }

    @Test
    fun `the page offers one kind of party and says it is new`() {
        val runtime = runtime()
        compose.setContent { NuvioTheme { PartyScreen(onBackPress = {}, runtime = runtime) } }
        val shown = texts(compose)
        assertOwnNamesOnly(shown)
        assertTrue("$shown", "New: not tried on two TVs yet." in shown)
        assertFalse("$shown", "Curtain party" in shown)
    }

    @Test
    fun `choosing a name and picture shows no other app's name`() {
        val runtime = runtime()
        compose.setContent { NuvioTheme { PartyLookDialog(runtime = runtime, onDone = {}) } }
        assertOwnNamesOnly(texts(compose))
    }

    @Test
    fun `a party that cannot connect says why in plain words`() {
        val active = PartyState(status = PartyStatus.CONNECTING)
        compose.setContent {
            NuvioTheme {
                Text(partyStatusLine(active.copy(problem = PartyTransportProblem.NO_RELAY_REACHABLE)))
                Text(partyStatusLine(active.copy(problem = PartyTransportProblem.DEVICE_CLOCK_REJECTED)))
            }
        }
        assertEquals(
            listOf(
                "Can't reach the watch party service. Check this TV's internet connection.",
                "This TV's date or time looks wrong. Correct it in the TV's settings, then start or join again.",
            ),
            texts(compose),
        )
    }
}
