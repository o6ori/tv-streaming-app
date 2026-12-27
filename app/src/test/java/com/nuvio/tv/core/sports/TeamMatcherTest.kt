package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeamMatcherTest {
    private val hour = 3_600_000L
    private val noon = 1_800_000_000_000L
    private val link = SportsLink.Direct("https://v", "v")
    private fun team(name: String, short: String = name, abbreviation: String? = null) = SportsTeam("k:$name", name, short, abbreviation)
    private fun game(id: String, competition: Competition, home: SportsTeam, away: SportsTeam, at: Long = noon) =
        ScheduledGame(id, competition.id, home, away, at, GamePhase.COMING, null, null)
    private fun event(title: String, at: Long? = noon, group: String? = null) = SportsEvent("e", title, at, null, group, link, "e", "events")
    private fun match(title: String, games: List<ScheduledGame>, at: Long? = noon, group: String? = null) =
        matchGame(event(title, at, group), games, now = noon)?.id

    private val united = game("united", Competitions.PREMIER_LEAGUE, team("Manchester United"), team("Tottenham Hotspur"))
    private val leeds = game("leeds", Competitions.PREMIER_LEAGUE, team("Leeds United"), team("West Ham United"))
    private val nfl = game("nfl", Competitions.NFL, team("Pittsburgh Steelers", "Steelers", "PIT"), team("Cincinnati Bengals", "Bengals", "CIN"))

    @Test
    fun `short names find the game`() {
        assertEquals("united", match("Man Utd v Spurs", listOf(united, leeds, nfl)))
        assertEquals("united", match("EPL: Tottenham vs. Manchester United (HD)", listOf(united, leeds, nfl)))
        assertEquals("nfl", match("NFL | Bengals @ Steelers", listOf(united, leeds, nfl)))
        assertEquals("nfl", match("Cincinnati at Pittsburgh", listOf(united, leeds, nfl)))
        assertEquals("nfl", match("CIN - PIT 4K", listOf(nfl)))
    }

    @Test
    fun `only near its start`() {
        assertEquals("united", match("Man Utd v Spurs", listOf(united), at = noon + 3 * hour))
        assertNull(match("Man Utd v Spurs", listOf(united), at = noon + 3 * hour + 1))
        assertEquals("today, for a link that says no time", "united", match("Man Utd v Spurs", listOf(united), at = null))
    }

    @Test
    fun `when unsure it links nothing`() {
        assertNull(match("United v Spurs", listOf(united, leeds)))
        assertNull(match("Man Utd TV", listOf(united)))
        assertNull(match("Man Utd v Arsenal", listOf(united)))
        assertNull(match("Manchester v Tottenham", listOf(united, game("city", Competitions.PREMIER_LEAGUE, team("Manchester City"), team("Tottenham Hotspur")))))
    }

    @Test
    fun `colleges of nearly the same name stay apart`() {
        val miami = game("miami", Competitions.CFB, team("Miami Hurricanes", "Hurricanes", "MIA"), team("Duke Blue Devils", "Blue Devils", "DUKE"))
        val ohio = game("ohio", Competitions.CFB, team("Miami (OH) RedHawks", "RedHawks", "M-OH"), team("Duke Blue Devils", "Blue Devils", "DUKE"))
        assertEquals("miami", match("Miami vs Duke", listOf(miami, ohio)))
        assertEquals("ohio", match("Miami (OH) vs Duke", listOf(miami, ohio)))
        val usc = game("usc", Competitions.CFB, team("USC Trojans", "Trojans", "USC"), team("UCLA Bruins", "Bruins", "UCLA"))
        val south = game("south", Competitions.CFB, team("South Carolina Gamecocks", "Gamecocks", "SC"), team("UCLA Bruins", "Bruins", "UCLA"))
        assertEquals("usc", match("USC v UCLA", listOf(usc, south)))
        assertEquals("south", match("South Carolina v UCLA", listOf(usc, south)))
    }

    @Test
    fun `a school's football and basketball teams stay apart`() {
        val duke = team("Duke Blue Devils", "Blue Devils")
        val unc = team("North Carolina Tar Heels", "Tar Heels")
        val both = listOf(game("foot", Competitions.CFB, duke, unc), game("hoops", Competitions.CBB, duke, unc))
        assertNull(match("Duke v North Carolina", both))
        assertEquals("hoops", match("Duke v North Carolina", both, group = "College Basketball"))
        assertEquals("foot", match("NCAAF: Duke v North Carolina", both))
    }
}
