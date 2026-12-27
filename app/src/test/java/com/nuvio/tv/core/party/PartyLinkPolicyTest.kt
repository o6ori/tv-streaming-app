package com.nuvio.tv.core.party

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLinkPolicyTest {

    @Test
    fun `plain public links may be shared`() {
        assertTrue(PartyLinkPolicy.isShareable("https://cdn.example.org/films/film.mkv"))
        assertTrue(PartyLinkPolicy.isShareable("http://203.0.113.9:8080/v/film.mp4?sig=abc123"))
    }

    @Test
    fun `account links and device links stay on this device`() {
        val refused = listOf(
            null,
            "",
            "magnet:?xt=urn:btih:abc",
            "torrent://abc",
            "http://127.0.0.1:8091/stream?link=abc",
            "http://localhost/video.mkv",
            "http://192.168.1.10:8096/Videos/1/stream.mkv",
            "http://10.0.0.4:8080/v.mkv",
            "http://172.20.1.1/v.mkv",
            "http://100.64.0.3/v.mkv",
            "http://nas/v.mkv",
            "http://box.local/v.mkv",
            "https://user:secret@example.org/v.mkv",
            "https://abc.download.real-debrid.com/d/XYZ/film.mkv",
            "https://lax1.rdeb.io/d/XYZ/film.mkv",
            "https://store-1.torbox.app/dl/film.mkv",
            "https://server.premiumize.me/dl/film.mkv",
            "https://addon.example.org/realdebrid=KEY/stream/film.mkv",
            "https://media.example.org/Videos/1/stream.mkv?api_key=abc",
            "https://media.example.org/emby/Videos/1/stream.mkv",
            "https://plex.example.org/library/parts/1/file.mkv?X-Plex-Token=abc",
        )
        refused.forEach { assertFalse(it.toString(), PartyLinkPolicy.isShareable(it)) }
    }

    @Test
    fun `links of every debrid service stay on this device`() {
        listOf(
            "https://45.download.real-debrid.com/d/ABC/film.mkv",
            "https://abc123.debrid.it/dl/xyz/film.mkv",
            "https://nexus-044.energycdn.com/dl/abc/film.mkv",
            "https://store-031.wnam.tb-cdn.io/zip/film.mkv",
            "https://s12.linksnappy.com/get/film.mkv",
            "https://dl4.deepbrid.com/dl/film.mkv",
        ).forEach { assertFalse(it, PartyLinkPolicy.isShareable(it)) }
    }

    @Test
    fun `addon links that carry a key or a sign-in stay on this device`() {
        listOf(
            "https://addon.example.org/eyJrZXkiOiJhYmMxMjM0NTYifQ/playback/film.mkv",
            "https://addon.example.org/resolve/9f8e7d6c5b4a39281706f5e4d3c2b1a0/film.mkv",
            "https://addon.example.org/123e4567-e89b-12d3-a456-426614174000/film.mkv",
            "https://cdn.example.org/film.mkv?token=abc",
            "https://cdn.example.org/film.mkv?user=sam&key=abc",
            "http://tv.example.org:8080/live/sam/secret/1234.ts",
            "http://tv.example.org:8080/sam/secret/1234",
            "http://tv.example.org:8080/movie/sam/secret/1234.mkv",
        ).forEach { assertFalse(it, PartyLinkPolicy.isShareable(it)) }
        assertTrue(PartyLinkPolicy.isShareable("https://archive.example.org/films/the-general-1926/the_general_1080p.mp4"))
    }

    @Test
    fun `a sports or live link is never passed on`() {
        val link = "https://cdn.example.org/live/index.m3u8"
        listOf("channel", "tv", "events", "sports").forEach { assertFalse(it, PartyLinkPolicy.isShareable(link, it)) }
        assertTrue(PartyLinkPolicy.isShareable("https://cdn.example.org/films/film.mkv", "movie"))
    }
}
