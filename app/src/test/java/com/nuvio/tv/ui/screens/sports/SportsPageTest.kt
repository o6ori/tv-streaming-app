package com.nuvio.tv.ui.screens.sports

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.GameScore
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.ScoreChoices
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsLink
import com.nuvio.tv.core.sports.SportsRow
import com.nuvio.tv.core.sports.SportsTeam
import com.nuvio.tv.core.sports.TableGroup
import com.nuvio.tv.core.sports.TableRow
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class SportsPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val link = SportsLink.Playlist("https://k3y/list", "My list")
    private fun events(group: String, count: Int) = (1..count).map { SportsEvent("$group$it", "$group $it", null, null, group, link, "$it", "tv") }
    private var state by mutableStateOf(
        SportsUiState(rows = listOf(SportsRow.Group("News", events("News", 3)), SportsRow.Group("Golf", events("Golf", 40))), links = listOf(link))
    )
    private val opened = mutableListOf<String>()
    private var focused: String? = null
    private val removed = mutableListOf<SportsLink>()

    private fun show(comeBackTo: String? = null) = compose.setContent {
        NuvioTheme {
            SportsPage(state, comeBackTo, SportsActions(onFocused = { focused = it }, onOpen = { opened += it.id }, onRemove = { removed += it }, table = { listOf(TableGroup("AFC", listOf(TableRow(1, "Bills", "12-3", null)))) }))
        }
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun `coming back lands on the card it was opened from, however far along`() {
        show(comeBackTo = "Golf30")
        compose.waitForIdle()
        assertEquals("Golf30", focused)
        press(Key.DirectionCenter)
        assertEquals(listOf("Golf30"), opened)
    }

    @Test
    fun `a row keeps its place`() {
        show(comeBackTo = "News2")
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        assertEquals("News2", focused)
    }

    @Test
    fun `the last card of a row leads back to its first, also in a long row`() {
        show(comeBackTo = "Golf40")
        compose.waitForIdle()
        assertEquals("Golf40", focused)
        press(Key.DirectionRight)
        assertEquals("Golf1", focused)
        press(Key.DirectionRight)
        assertEquals("Golf2", focused)
    }

    @Test
    fun `down from the large card lands on the first card of the row`() {
        val games = (1..5).map { GameCard(game.copy(id = "g$it"), null) }
        state = SportsUiState(games = listOf(GamesRow(Competitions.NFL, games)), hasGamesKey = true)
        show(comeBackTo = "featured:g1")
        compose.waitForIdle()
        press(Key.DirectionDown)
        assertEquals("g1", focused)
        repeat(4) { press(Key.DirectionRight) }
        assertEquals("g5", focused)
        press(Key.DirectionRight)
        assertEquals("g1", focused)
    }

    @Test
    fun `the large card begins again after its last game`() {
        val games = (1..3).map { GameCard(game.copy(id = "g$it"), null) }
        state = SportsUiState(games = listOf(GamesRow(Competitions.NFL, games)), hasGamesKey = true)
        show(comeBackTo = "featured:g1")
        compose.waitForIdle()
        val seen = (1..3).map { press(Key.DirectionRight); focused }
        assertEquals("$seen", "featured:g1", focused)
    }

    @Test
    fun `nothing on is said, with what each link answered`() {
        state = SportsUiState(links = listOf(link), unreachable = listOf("My list"))
        show()
        compose.onNodeWithText("Nothing is on right now").assertExists()
        compose.onNodeWithText("Not reachable right now: My list").assertExists()
    }

    @Test
    fun `links are shown by name only and can be removed`() {
        compose.setContent { NuvioTheme { SportsLinksDialog(listOf(link), {}, { removed += it }, {}) } }
        compose.onNodeWithText("My list").assertExists()
        compose.onNodeWithText("k3y", substring = true).assertDoesNotExist()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf<SportsLink>(link), removed)
    }

    @Test
    fun `a card whose start is not known claims nothing about being on`() {
        show()
        compose.onAllNodesWithText("on air", ignoreCase = true).assertCountEquals(0)
    }

    @Test
    fun `why there are no games stands on top, above what the links offer`() {
        state = state.copy(hasGamesKey = true, gamesProblem = com.nuvio.tv.core.sports.ScheduleProblem.USED_UP)
        show()
        val note = compose.onNodeWithText("Today's requests for games are used up. Scores go on tomorrow.").getBoundsInRoot()
        assertTrue(note.bottom <= compose.onNodeWithText("News 1", substring = true).getBoundsInRoot().top)
    }

    @Test
    fun `only a wide picture fills its card`() {
        assertTrue(fillsCard(1280f, 720f))
        assertTrue(!fillsCard(400f, 400f))
        assertTrue(!fillsCard(300f, 450f))
        assertTrue(!fillsCard(900f, 200f))
        assertTrue(!fillsCard(Float.NaN, Float.NaN))
    }

    private val game = ScheduledGame(
        "g", "nfl", SportsTeam("nfl:1", "Bengals", "Bengals", null), SportsTeam("nfl:2", "Steelers", "Steelers", null), 0, GamePhase.ON, GameScore(21, 7), null
    )

    @Test
    fun `a game shows its score, unless scores are hidden`() {
        state = SportsUiState(games = listOf(GamesRow(Competitions.NFL, listOf(GameCard(game, null)))), hasGamesKey = true)
        show()
        compose.onNodeWithText("21").assertExists()
        state = state.copy(choices = ScoreChoices(hideScores = true))
        compose.waitForIdle()
        compose.onNodeWithText("21").assertDoesNotExist()
        compose.onAllNodesWithText("Bengals").assertCountEquals(2)
    }

    @Test
    fun `the large card goes through the games with Left and Right`() {
        val later = game.copy(id = "h", home = SportsTeam("nfl:3", "Jets", "Jets", null), phase = GamePhase.COMING, score = null, startsAt = System.currentTimeMillis() + 60_000)
        state = SportsUiState(games = listOf(GamesRow(Competitions.NFL, listOf(GameCard(later, null), GameCard(game, null)))), hasGamesKey = true)
        show(comeBackTo = "featured:g")
        compose.waitForIdle()
        assertEquals("featured:g", focused)
        press(Key.DirectionRight)
        assertEquals("featured:h", focused)
        press(Key.DirectionLeft)
        assertEquals("featured:g", focused)
    }

    @Test
    fun `a sport's button leaves only its games, and what is on stands in one row`() {
        val nba = game.copy(id = "n", competition = "nba")
        val coming = game.copy(id = "c", phase = GamePhase.COMING, score = null)
        val event = SportsEvent("e", "Bengals", null, null, null, link, "e", "tv")
        val full = SportsUiState(
            rows = listOf(SportsRow.Live(listOf(event)), SportsRow.Group("News", events("News", 1))),
            games = listOf(GamesRow(Competitions.NFL, listOf(GameCard(game, event), GameCard(coming, null))), GamesRow(Competitions.NBA, listOf(GameCard(nba, null)))),
            choices = ScoreChoices(teams = mapOf("nfl:1" to "Bengals"))
        )
        assertEquals(listOf("live" to listOf("g", "n"), "games:nfl" to listOf("c"), "group:News" to listOf("News1")), pageRows(full).map { row -> row.key to row.cards.map { it.id } })
        assertEquals(listOf("live" to listOf("n")), pageRows(full, SportsFilter.Sport("nba")).map { row -> row.key to row.cards.map { it.id } })
        assertEquals(listOf("g", "n", "c"), featuredGames(full).map { it.id })
        assertEquals(listOf("american-football", "nba"), sportsShown(full))
    }

    @Test
    fun `soccer names the home team first, American sports the visitors`() {
        assertEquals(listOf("Steelers" to 7, "Bengals" to 21), sides(game).map { it.first.name to it.second })
        assertEquals("Bengals", sides(game.copy(competition = Competitions.PREMIER_LEAGUE.id)).first().first.name)
    }

    @Test
    fun `a team's colour is dark enough for white words, and a badge without colour gets the plain one`() {
        assertTrue(teamColour(IntArray(100) { 0xFFFFD000.toInt() }).luminance() <= .11f)
        val navy = teamColour(IntArray(100) { 0xFF1B3A7A.toInt() })
        assertTrue("a dark blue stays blue: $navy", navy.blue > navy.red * 2)
        assertEquals(NO_TEAM_COLOUR, teamColour(IntArray(100) { 0xFFFFFFFF.toInt() }))
    }

    @Test
    fun `a game without a link says so and leads to its table`() {
        state = SportsUiState(games = listOf(GamesRow(Competitions.NFL, listOf(GameCard(game, null)))), hasGamesKey = true)
        show(comeBackTo = "g")
        compose.waitForIdle()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Steelers at Bengals").assertExists()
        compose.onNode(isFocused() and hasAnyAncestor(isDialog())).performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionDown); pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onNodeWithText("Bills").assertExists()
        compose.onNodeWithText("12-3").assertExists()
    }

    @Test
    fun `holding OK offers a second game, picking it is said on top and Back calls it off`() {
        val paired = mutableListOf<String?>()
        lateinit var back: OnBackPressedDispatcher
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            NuvioTheme { SportsPage(state, "News1", SportsActions(onOpen = { opened += it.id }, onPair = { paired += it?.id; state = state.copy(pairing = it) })) }
        }
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(900); keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), opened)
        compose.onNode(isFocused() and hasAnyAncestor(isDialog())).performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf<String?>("News1"), paired)
        compose.onNodeWithText("Pick the game to watch with News 1. Press Back to stop.").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("News2"), opened)
        compose.runOnUiThread { back.onBackPressed() }
        compose.waitForIdle()
        assertEquals(listOf<String?>("News1", null), paired)
    }
}
