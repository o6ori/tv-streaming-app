package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsRowsTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L
    private val link = SportsLink.Direct("https://v/1", "v")
    private fun event(title: String, at: Long? = null, group: String? = null) =
        SportsEvent("id:$title", title, at, null, group, link, title, "events")

    @Test
    fun `live first, then what is coming, then the channels by group`() {
        val rows = sportsRows(
            listOf(event("Later", now + 5 * hour), event("Ch 1", group = "News"), event("On", now - hour), event("Soon", now + hour), event("Ch 2", group = "Golf"), event("Ch 3", group = "News")),
            now
        )
        assertEquals(listOf(SportsRow.Live::class, SportsRow.Soon::class, SportsRow.Group::class, SportsRow.Group::class), rows.map { it::class })
        assertEquals(listOf("On"), rows[0].events.map { it.title })
        assertEquals(listOf("Soon", "Later"), rows[1].events.map { it.title })
        assertEquals(listOf("News", "Golf"), rows.drop(2).map { (it as SportsRow.Group).name })
        assertEquals(listOf("Ch 1", "Ch 3"), rows[2].events.map { it.title })
    }

    @Test
    fun `a game that ended is gone, and a week ahead is far enough`() {
        assertTrue(sportsRows(listOf(event("Old", now - 7 * hour), event("Far", now + 8 * 24 * hour)), now).isEmpty())
    }

    @Test
    fun `a channel that says when it was added is still a channel`() {
        val channel = event("Ch", now - 5000 * hour, "News").copy(type = "tv")
        assertEquals(listOf("Ch"), sportsRows(listOf(channel), now).single().events.map { it.title })
    }

    @Test
    fun `no empty rows, and what has no group comes last`() {
        val rows = sportsRows(listOf(event("A"), event("B", group = "G")), now)
        assertEquals(listOf("G", null), rows.map { (it as SportsRow.Group).name })
    }
}
