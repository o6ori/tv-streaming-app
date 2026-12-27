package com.nuvio.tv.core.scout.ask

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.scout.ScoutArtwork
import com.nuvio.tv.domain.repository.WatchProgressRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Nothing goes to an AI service before the viewer has seen the words and pressed OK, and never from a kids profile. */
class AskDoorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val profile = MutableStateFlow(1)
    private var stored = AskKeys(AskProvider.CHATGPT, mapOf(AskProvider.CHATGPT to AskConfig(AskProvider.CHATGPT, "k"), AskProvider.GROQ to AskConfig(AskProvider.GROQ, "g")))
    private var limit: RatingLimit? = null
    private val sent = ArrayList<AskHttpRequest>()
    private val context = mockk<Context>(relaxed = true) { every { filesDir } answers { folder.root } }

    private fun door() = AskDoor(
        context,
        mockk { every { current() } answers { stored } },
        dagger.Lazy { mockk<RatingLimitGate> { every { activeLimit() } answers { limit } } },
        mockk<ProfileManager> { every { activeProfileId } returns profile }
    )

    private fun service(door: AskDoor): AskService {
        val transport = mockk<OkHttpAskTransport> {
            coEvery { send(capture(sent)) } returns AskHttpResponse(200, """{"choices":[{"finish_reason":"stop","message":{"content":"{\"rowName\":\"x\",\"titles\":[]}"}}]}""")
        }
        val taste = object : AskTasteSource {
            override suspend fun taste() = AskTaste(likedTitles = listOf("Primer"))
        }
        val progress = mockk<WatchProgressRepository> {
            every { tasteHistory } returns flowOf(emptyList())
            every { allProgress } returns flowOf(emptyList())
        }
        return AskService(context, transport, mockk(), mockk<ScoutArtwork>(), door, { progress }, mockk(), setOf(taste), { mockk { every { meter } returns mockk(relaxed = true) { coEvery { tryReserve(any()) } returns true } } })
    }

    @Test
    fun `the first question shows the words and sends nothing, then exactly those words go`() = runTest {
        val door = door()
        val service = service(door)
        val first = service.ask("something twisty") as AskOutcome.NeedsOk
        assertTrue(sent.isEmpty())
        assertEquals(AskProvider.CHATGPT, first.ask.provider)
        assertTrue("something twisty" in first.ask.prompt.user && "Primer" in first.ask.prompt.user)

        door.agree(first.ask.provider)
        assertTrue(service.ask("something twisty") is AskOutcome.Failed)
        val body = kotlinx.serialization.json.Json.parseToJsonElement(sent.last().body!!).toString()
        assertTrue(kotlinx.serialization.json.JsonPrimitive(first.ask.prompt.user).toString() in body)
        assertTrue(kotlinx.serialization.json.JsonPrimitive(first.ask.prompt.system).toString() in body)
    }

    @Test
    fun `no other use of the AI sends anything before the OK`() = runTest {
        val service = service(door())
        val titles = listOf(AskCandidate("movie:1", "Primer", 2004, false))
        assertNull(service.sortPicks(titles))
        assertNull(service.checkMood("tense", titles))
        assertNull(service.tagTitles(titles, listOf("twist")))
        assertEquals(AskRecipeResult.TryLater, service.recipeFor("something twisty"))
        assertTrue(service.writeSummary() is AskSummaryOutcome.NeedsOk)
        assertTrue("Primer" in service.sortNeedsOk(titles)!!.prompt.user)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `an OK is for one service and one profile, and a removed key takes it back`() {
        val door = door()
        door.agree(AskProvider.CHATGPT)
        assertTrue(door().agreed(AskProvider.CHATGPT))
        assertFalse(door.agreed(AskProvider.GROQ))
        profile.value = 2
        assertFalse(door.agreed(AskProvider.CHATGPT))
        profile.value = 1
        door.withdraw(AskProvider.CHATGPT)
        assertFalse(door.agreed(AskProvider.CHATGPT))
    }

    @Test
    fun `a kids profile sends nothing, even with a key and an old OK`() = runTest {
        val door = door()
        door.agree(AskProvider.CHATGPT)
        for (kids in listOf(RatingLimit.KIDS, RatingLimit.PG, RatingLimit.PRESCHOOL)) {
            limit = kids
            assertNull(door.agreedConfig())
            assertEquals(AskOutcome.Failed(AskFailure.NOT_FOR_KIDS), service(door).ask("anything"))
        }
        limit = RatingLimit.TEEN
        assertTrue(door.agreedConfig() != null)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `without a key there is nothing to agree to`() = runTest {
        stored = AskKeys()
        assertEquals(AskOutcome.Failed(AskFailure.NO_KEY), service(door()).ask("anything"))
        assertNull(service(door()).sortNeedsOk(emptyList()))
    }
}
