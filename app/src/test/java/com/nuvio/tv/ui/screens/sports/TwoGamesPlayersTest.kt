package com.nuvio.tv.ui.screens.sports

import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.MultiviewSupport
import com.nuvio.tv.core.sports.TwoGamesController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stands in for a player: remembers what it was told. */
internal class FakeGame(val number: Int, val trouble: (GameTrouble) -> Unit, private val log: MutableList<String>) : GamePlayback {
    val opened = mutableListOf<String>()
    var height: Int? = -1
    var heard = false
    var released = false
    override fun open(link: LiveLink) { opened += link.name; log += "open $number ${link.name}" }
    override fun limit(maxHeight: Int?) { height = maxHeight }
    override fun hear(on: Boolean) { heard = on }
    var pictures = Pictures(0, 0)
    override fun pictures() = pictures
    override fun release() { released = true; log += "release $number" }
}

class TwoGamesPlayersTest {
    private val log = mutableListOf<String>()
    private val made = mutableListOf<FakeGame>()
    private fun request(name: String) = LiveRequest(name, listOf(LiveLink("https://$name/1", "$name 1"), LiveLink("https://$name/2", "$name 2")))
    private fun players(support: MultiviewSupport): Pair<TwoGamesController, TwoGamesPlayers> {
        val controller = TwoGamesController(support)
        val players = TwoGamesPlayers(listOf(request("A"), request("B")), controller) { index, trouble -> FakeGame(index, trouble, log).also(made::add) }
        players.sync()
        return controller to players
    }

    @Test
    fun `both play, one is heard, small ones ask for 720p at most`() {
        val (controller, players) = players(MultiviewSupport.TWO)
        assertEquals(listOf("open 0 A 1", "open 1 B 1"), log)
        assertEquals(listOf(true, false), made.map { it.heard })
        assertEquals(listOf<Int?>(720, 720), made.map { it.height })
        controller.hear(1)
        players.sync()
        assertEquals(listOf(false, true), made.map { it.heard })
        assertEquals("changing the sound opens nothing again", 2, log.size)
    }

    @Test
    fun `full screen lets the other player go and Back opens it again at its live moment`() {
        val (controller, players) = players(MultiviewSupport.TWO)
        controller.enlarge(0)
        players.sync()
        assertTrue(made[1].released)
        assertNull(made[0].height)
        controller.back()
        players.sync()
        assertEquals(listOf("open 0 A 1", "open 1 B 1", "release 1", "open 1 B 1"), log)
    }

    @Test
    fun `one at a time never has two players, the old one goes first`() {
        val (controller, players) = players(MultiviewSupport.SWITCH_ONLY)
        controller.swap()
        players.sync()
        assertEquals(listOf("open 0 A 1", "release 0", "open 1 B 1"), log)
    }

    @Test
    fun `a dead link leads to the next one, and the last one is said without touching the other game`() {
        val (_, players) = players(MultiviewSupport.TWO)
        made[1].trouble(GameTrouble.LINK)
        assertEquals("open 1 B 2", log.last())
        made[1].trouble(GameTrouble.LINK)
        assertEquals(setOf(1), players.out.value)
        assertTrue(made[1].released)
        assertEquals(false, made[0].released)
        players.retry(1)
        assertEquals(emptySet<Int>(), players.out.value)
        assertEquals("open 1 B 1", log.last())
    }

    @Test
    fun `a refused decoder leaves the other game playing, one at a time from then on`() {
        val (controller, _) = players(MultiviewSupport.TWO)
        made[1].trouble(GameTrouble.DECODER)
        assertTrue(controller.state.value.oneAtATime)
        assertTrue(made[1].released)
        assertEquals(false, made[0].released)
        assertTrue(made[0].heard)
    }

    @Test
    fun `a decoder refused with only one playing is a link that does not play here`() {
        players(MultiviewSupport.SWITCH_ONLY)
        made[0].trouble(GameTrouble.DECODER)
        assertEquals("open 0 A 2", log.last())
    }

    @Test
    fun `two pictures that keep stuttering become one, a short stutter does not`() {
        val (controller, players) = players(MultiviewSupport.TWO)
        fun look(dropped: Int) {
            made[1].pictures = made[1].pictures.let { Pictures(it.shown + 300, it.dropped + dropped) }
            players.look()
        }
        players.look()
        look(200); look(200); look(1); look(200); look(200)
        assertEquals(false, controller.state.value.oneAtATime)
        look(200)
        assertTrue(controller.state.value.oneAtATime)
        assertEquals("the one that is heard stays", false, made[0].released)
        assertTrue(made[1].released)
    }

    @Test
    fun `out of sight nothing plays, and late words from a player that is gone change nothing`() {
        val (_, players) = players(MultiviewSupport.TWO)
        val old = made.toList()
        players.show(false)
        assertTrue(old.all { it.released })
        old[0].trouble(GameTrouble.LINK)
        assertEquals("release 1", log.last())
        players.show(true)
        assertEquals(listOf("open 0 A 1", "open 1 B 1"), log.takeLast(2))
    }
}
