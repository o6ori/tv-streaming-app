package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistReaderTest {
    private val from = "http://list.example/tv/list.m3u?key=abc"

    private fun read(text: String, limit: Int = 5_000) = readPlaylist(text.split("\n").asSequence(), from, limit)
    private fun channels(text: String, limit: Int = 5_000) = read(text, limit) as PlaylistResult.Channels

    @Test
    fun `reads name, group, logo and address`() {
        val found = channels(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="one" tvg-logo="http://a/logo.png" group-title="Football",Channel One
            http://a/1.m3u8
            """.trimIndent()
        )
        assertEquals(listOf(SportsChannel("Channel One", "Football", "http://a/logo.png", "http://a/1.m3u8")), found.channels)
        assertFalse(found.more)
    }

    @Test
    fun `a comma inside quotes does not end the details`() {
        val one = channels("#EXTM3U\n#EXTINF:-1 group-title=\"News, sport\" tvg-name=\"x\",One, two\nhttp://a/1").channels.single()
        assertEquals("News, sport", one.group)
        assertEquals("One, two", one.name)
    }

    @Test
    fun `a missing name falls back to the listed one, then to a number`() {
        val found = channels("#EXTM3U\n#EXTINF:-1 tvg-name=\"Listed\",\nhttp://a/1\n#EXTINF:-1\nhttp://a/2\nhttp://a/3").channels
        assertEquals(listOf("Listed", "2", "3"), found.map { it.name })
    }

    @Test
    fun `an address without a site is read from where the list is`() {
        val found = channels("#EXTM3U\n#EXTINF:-1,A\none.ts\n#EXTINF:-1,B\n/two.ts\n#EXTINF:-1,C\n//b.example/three").channels
        assertEquals(
            listOf("http://list.example/tv/one.ts", "http://list.example/two.ts", "http://b.example/three"),
            found.map { it.url }
        )
    }

    @Test
    fun `addresses that are not web video are left out`() {
        val found = channels("#EXTM3U\n#EXTINF:-1,A\nfile:///sdcard/x\n#EXTINF:-1,B\nudp://@239.0.0.1:1234\n#EXTINF:-1,C\nhttps://a/3").channels
        assertEquals(listOf("C"), found.map { it.name })
    }

    @Test
    fun `Windows line ends and a byte order mark are read past`() {
        val found = channels("\uFEFF#EXTM3U\r\n#EXTINF:-1 group-title=\"G\",A\r\nhttp://a/1\r\n\r\n").channels
        assertEquals(SportsChannel("A", "G", null, "http://a/1"), found.single())
    }

    @Test
    fun `a group line and the headers a player needs are kept`() {
        val found = channels(
            "#EXTM3U\n#EXTINF:-1,A\n#EXTGRP:Tennis\n#EXTVLCOPT:http-user-agent=Box 1\n#EXTVLCOPT:http-referrer=http://r/\nhttp://a/1\n#EXTINF:-1,B\nhttp://a/2"
        ).channels
        assertEquals("Tennis", found[0].group)
        assertEquals(mapOf("User-Agent" to "Box 1", "Referer" to "http://r/"), found[0].headers)
        assertEquals(null, found[1].group)
        assertTrue(found[1].headers.isEmpty())
    }

    @Test
    fun `a long list keeps the first ones, says so and stops reading`() {
        var read = 0
        val lines = sequence {
            yield("#EXTM3U")
            for (n in 1..1_000_000) { read++; yield("#EXTINF:-1,Channel $n"); yield("http://a/$n") }
        }
        val found = readPlaylist(lines, from) as PlaylistResult.Channels
        assertEquals(5_000, found.channels.size)
        assertEquals("Channel 5000", found.channels.last().name)
        assertTrue(found.more)
        assertEquals(5_001, read)
    }

    @Test
    fun `exactly as many as fit is not called more`() {
        assertFalse(channels("#EXTM3U\n#EXTINF:-1,A\nhttp://a/1\n#EXTINF:-1,B\nhttp://a/2\n", limit = 2).more)
    }

    @Test
    fun `a page, an empty file and a list without channels say why`() {
        assertEquals(PlaylistResult.Unreadable(PlaylistProblem.NOT_A_LIST), read("<!DOCTYPE html>\n<html>sign in</html>"))
        assertEquals(PlaylistResult.Unreadable(PlaylistProblem.EMPTY), read(""))
        assertEquals(PlaylistResult.Unreadable(PlaylistProblem.EMPTY), read("\r\n \n"))
        assertEquals(PlaylistResult.Unreadable(PlaylistProblem.NO_CHANNELS), read("#EXTM3U\n"))
    }

    @Test
    fun `the pieces of one stream are not channels`() {
        assertEquals(PlaylistResult.OneStream, read("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\na.ts\n#EXTINF:6.0,\nb.ts"))
        assertEquals(PlaylistResult.OneStream, read("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8"))
    }
}
