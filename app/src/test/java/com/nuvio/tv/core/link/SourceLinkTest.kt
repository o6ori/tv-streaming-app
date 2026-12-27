package com.nuvio.tv.core.link

import com.nuvio.tv.core.link.SourceLink.Addon
import com.nuvio.tv.core.link.SourceLink.Direct
import com.nuvio.tv.core.link.SourceLink.Rejected
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceLinkTest {
    private fun check(raw: String, expected: SourceLink) = assertEquals(raw, expected, normalizeSourceLink(raw))

    @Test
    fun `spaces and line breaks around a link are dropped`() {
        check("  https://films.example/a.mp4 \n", Direct("https://films.example/a.mp4"))
    }

    @Test
    fun `a link without a scheme gets https`() {
        check("films.example/a.mp4", Direct("https://films.example/a.mp4"))
        check("192.168.1.20:8080/a.mkv", Direct("https://192.168.1.20:8080/a.mkv"))
        check("addon.example/manifest.json", Addon("https://addon.example/manifest.json"))
    }

    @Test
    fun `http stays http and upper case schemes work`() {
        check("http://192.168.1.20/a.mkv", Direct("http://192.168.1.20/a.mkv"))
        check("HTTPS://films.example/A.mp4", Direct("https://films.example/A.mp4"))
    }

    @Test
    fun `a stremio link is an addon`() {
        check("stremio://host.example/manifest.json", Addon("https://host.example/manifest.json"))
        check("nuvio://host.example/abc", Addon("https://host.example/abc/manifest.json"))
    }

    @Test
    fun `an addon's settings page leads to the addon itself`() {
        check("https://sports.example/configure#!start", Addon("https://sports.example/manifest.json"))
        check("https://sports.example/quality=hd/configure/", Addon("https://sports.example/quality=hd/manifest.json"))
    }

    @Test
    fun `the questions in a link are kept`() {
        check("https://films.example/a.m3u8?token=x&b=1", Direct("https://films.example/a.m3u8?token=x&b=1"))
        check("https://a.example/manifest.json?key=1", Addon("https://a.example/manifest.json?key=1"))
    }

    @Test
    fun `settings written into an addon's link are taken as they are`() {
        val set = "a.example/providers=x,y|sort=size|key={\"a\":[1]}/manifest.json"
        check("https://$set", Addon("https://$set"))
        check("stremio://$set", Addon("https://$set"))
        assertEquals("https://a.example/providers=x,y|sort=size|key={\"a\":[1]}", addonBaseUrl(set))
    }

    @Test
    fun `a space inside a link is written the way servers read it`() {
        check("https://films.example/my film.mp4", Direct("https://films.example/my%20film.mp4"))
        check("https://my films.example/a.mp4", Rejected(LinkProblem.NOT_A_LINK))
    }

    @Test
    fun `what cannot be played says why`() {
        check("ftp://films.example/a.mp4", Rejected(LinkProblem.UNSUPPORTED_TYPE))
        check("file:///sdcard/a.mp4", Rejected(LinkProblem.UNSUPPORTED_TYPE))
        check("javascript:alert(1)", Rejected(LinkProblem.UNSUPPORTED_TYPE))
        check("magnet:?xt=urn:btih:abc", Rejected(LinkProblem.TORRENT))
        check("   ", Rejected(LinkProblem.EMPTY))
        check("spider man", Rejected(LinkProblem.NOT_A_LINK))
        check("spiderman", Rejected(LinkProblem.NOT_A_LINK))
        check("https://", Rejected(LinkProblem.NOT_A_LINK))
    }

    @Test
    fun `the addon field takes every way of writing an addon`() {
        listOf(
            "stremio://a.example/x/manifest.json", "a.example/x", "https://a.example/x/", "https://a.example/x/configure"
        ).forEach { assertEquals(it, "https://a.example/x", addonBaseUrl(it)) }
        assertEquals(null, addonBaseUrl("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun `a video link gets a readable title`() {
        assertEquals("Tears of Steel 2012", linkTitle("https://films.example/x/Tears.of.Steel_2012.mkv?token=a"))
        assertEquals("Größe 1+1", linkTitle("https://films.example/Gr%C3%B6%C3%9Fe%201+1.mp4"))
        assertEquals("store.example", linkTitle("https://www.store.example/dl/1b4e28ba"))
        assertEquals("films.example", linkTitle("https://films.example"))
    }

    @Test
    fun `video links are told by their ending and by what the server says`() {
        assertEquals("https://a.example/live.M3U8?x=1", videoLink("a.example/live.M3U8?x=1"))
        assertEquals(null, videoLink("a.example/x"))
        assertEquals(null, videoLink("a.ts"))
        assertEquals(true, LinkProbe.isVideoType("video/mp4"))
        assertEquals(true, LinkProbe.isVideoType("application/vnd.apple.mpegURL; charset=utf-8"))
        assertEquals(false, LinkProbe.isVideoType("text/html"))
        assertEquals(false, LinkProbe.isVideoType(null))
    }
}
