package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shapes of highlightly.net's documentation of December 2026; not yet compared with an answer to a real key. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HighlightlyTest {
    private fun team(id: Int, name: String) = """{"id":$id,"logo":"https://l/$id.png","name":"${name.substringAfterLast(' ')}","displayName":"$name","abbreviation":"X$id"}"""
    private fun one(competition: Competition, state: String, home: String = "Cincinnati Bengals", away: String = "Pittsburgh Steelers") = readGames(
        competition,
        """{"data":[{"id":7,"league":"${competition.league}","season":2026,"date":"2026-12-26T18:00:00.000Z","homeTeam":${team(1, home)},"awayTeam":${team(2, away)},"state":$state}],
        "pagination":{"totalCount":130,"offset":0,"limit":100},"plan":{"tier":"BASIC","message":"x"}}"""
    )!!

    @Test
    fun `a running football game`() {
        val page = one(Competitions.NFL, """{"period":2,"clock":8,"description":"In progress","score":{"current":"21 - 7","firstPeriod":"0 - 0"}}""")
        assertEquals(130, page.total)
        val game = page.games.single()
        assertEquals("Cincinnati Bengals", game.home.name)
        assertEquals("Bengals", game.home.short)
        assertEquals(GamePhase.ON, game.phase)
        assertEquals(GameScore(21, 7), game.score)
        assertEquals(1_798_308_000_000L, game.startsAt)
    }

    @Test
    fun `basketball gives points by period, baseball by inning`() {
        assertEquals(GameScore(55, 48), one(Competitions.NBA, """{"description":"Half time","score":{"homeTeam":[30,25],"awayTeam":[20,28]}}""").games.single().score)
        val baseball = one(Competitions.MLB, """{"description":"Finished","score":{"current":"5 - 3","home":{"hits":9,"innings":[1,4]},"away":{"innings":[0,3]}}}""").games.single()
        assertEquals(GameScore(5, 3), baseball.score)
        assertEquals(GamePhase.OVER, baseball.phase)
    }

    @Test
    fun `the part of the game that is on is told, and never for one that is over`() {
        assertEquals(3, one(Competitions.NBA, """{"description":"In progress","period":3}""").games.single().period)
        assertNull(one(Competitions.NBA, """{"description":"Finished","period":4}""").games.single().period)
        assertNull(one(Competitions.PREMIER_LEAGUE, """{"description":"First half","period":1}""").games.single().period)
    }

    @Test
    fun `before the start there is no score, and odd games do no harm`() {
        val coming = one(Competitions.NBA, """{"description":"Scheduled","score":{"homeTeam":[0],"awayTeam":[0]}}""").games.single()
        assertEquals(GamePhase.COMING, coming.phase)
        assertNull(coming.score)
        assertEquals(GamePhase.OFF, one(Competitions.NFL, """{"description":"Postponed"}""").games.single().phase)
        assertNull(readGames(Competitions.NFL, "<html>"))
        assertTrue(readGames(Competitions.NFL, """{"data":[{"id":1},{"id":2,"date":"soon"}]}""")!!.games.isEmpty())
    }

    @Test
    fun `soccer names its states its own way`() {
        val state = { text: String -> one(Competitions.PREMIER_LEAGUE, """{"description":"$text","clock":61,"score":{"current":"2 - 1","penalties":null}}""").games.single() }
        assertEquals(GamePhase.ON, state("Second half").phase)
        assertEquals(61, state("Second half").minute)
        assertEquals(GamePhase.OVER, state("Finished after penalties").phase)
        assertEquals(GamePhase.COMING, state("Not started").phase)
        assertEquals("a word it does not know", GamePhase.OFF, state("Unknown").phase)
    }

    @Test
    fun `tables of all three shapes`() {
        val soccer = readTable("""{"groups":[{"name":"Premier League","standings":[{"position":4,"points":63,"team":{"id":1,"name":"Aston Villa"},"total":{"games":35,"wins":19,"draws":6,"loses":10}}]}]}""")!!
        assertEquals(TableGroup("Premier League", listOf(TableRow(4, "Aston Villa", "19-6-10", "63"))), soccer.single())
        val nfl = readTable("""{"data":[{"leagueName":"American Football Conference","year":2026,"data":[
            {"team":{"id":1,"displayName":"Buffalo Bills"},"statistics":[{"value":"12","displayName":"Wins"},{"value":"3","displayName":"Losses"}]},
            {"team":{"id":2,"displayName":"New York Jets"},"statistics":[{"value":"4-11","displayName":"Overall"}]}]}]}""")!!
        assertEquals(listOf("12-3", "4-11"), nfl.single().rows.map { it.record })
        assertEquals(listOf(1, 2), nfl.single().rows.map { it.position })
        val mlb = readTable("""{"data":[{"leagueName":"National League","data":[{"id":3,"name":"Dodgers","stats":[{"abbreviation":"W","displayValue":"98"},{"abbreviation":"L","displayValue":"64"}]}]}]}""")!!
        assertEquals("98-64", mlb.single().rows.single().record)
        assertNull(readTable("nope"))
    }
}
