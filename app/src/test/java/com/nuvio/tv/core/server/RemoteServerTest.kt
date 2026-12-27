package com.nuvio.tv.core.server

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class RemoteServerTest {
    private var time = 1_000_000L
    private val seen = mutableListOf<String>()
    private var sender: String? = "192.168.1.20"
    private var mayLeave = true
    private var screenBusy = false
    private val waiting = mutableListOf<() -> Unit>()
    private val servers = mutableListOf<RemoteServer>()
    private val remote = PhoneRemote(
        page = { "<html>$it</html>" },
        now = { time },
        press = { seen += "key $it" },
        onScreen = { if (screenBusy) waiting += it else it() },
        listen = { token, page, actions, _ ->
            RemoteServer(token, page, actions, 0, { time }) { sender }.also { it.start(5_000, false); servers += it }
        }
    ).apply {
        target = object : RemoteTarget {
            override fun maySearch() = mayLeave
            override fun search(words: String) { seen += "search $words" }
            override fun open(title: RemoteTitle) { seen += "open ${title.id}" }
            override fun touched() = Unit
        }
    }

    @After fun stop() = servers.forEach { it.stop() }

    private fun String.token() = substringAfter("t=")
    private fun ask(path: String, token: String?, body: String? = null, uri: String = "/api/do"): Pair<Int, String> {
        val port = path.substringAfter(':').substringBefore('/')
        val connection = URL("http://127.0.0.1:$port$uri").openConnection() as HttpURLConnection
        connection.connectTimeout = 2_000
        if (token != null) connection.setRequestProperty(RemoteServer.TOKEN_HEADER, token)
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = connection.responseCode
        return code to (if (code < 400) connection.inputStream else connection.errorStream)?.bufferedReader()?.readText().orEmpty()
    }
    private val ok = """{"do":"key","key":"OK"}"""

    @Test
    fun `without the code, or from outside the home, nothing gets through and no phone is paired`() {
        val path = remote.showCode()!!
        assertEquals(403, ask(path, null, ok).first)
        assertEquals(403, ask(path, "0000000000", ok).first)
        assertEquals(403, ask(path, null, uri = "/?t=no").first)
        sender = "8.8.8.8"
        assertEquals(403, ask(path, path.token(), ok).first)
        assertFalse(remote.paired.value)
        assertTrue(seen.isEmpty())
        sender = "192.168.1.20"
        assertEquals(200, ask(path, path.token(), ok).first)
        assertTrue(remote.paired.value)
        assertEquals(listOf("key OK"), seen)
    }

    @Test
    fun `what counts as home`() {
        listOf("192.168.0.3", "10.2.1.9", "172.20.1.1", "127.0.0.1", "169.254.3.4", "::1", "fe80::1%wlan0", "fd12:3456::1").forEach { assertTrue(it, fromHome(it)) }
        listOf("8.8.8.8", "172.32.0.1", "2001:4860:4860::8888", "example.com", "", null).forEach { assertFalse("$it", fromHome(it)) }
    }

    @Test
    fun `it listens only for the code or a paired phone, and not while the app is away`() {
        remote.showCode()
        remote.hideCode()
        assertNull(remote.path())
        val path = remote.showCode()!!
        ask(path, path.token(), ok)
        remote.hideCode()
        assertNotNull(remote.path())
        remote.appHidden()
        assertNull(remote.path())
        remote.appShown()
        assertEquals(path.token(), remote.path()!!.token())
    }

    @Test
    fun `disconnect and twelve hours both end a pairing for good`() {
        val path = remote.showCode()!!
        ask(path, path.token(), ok)
        remote.disconnect()
        assertFalse(remote.paired.value)
        val next = remote.path()!!
        assertFalse(next.token() == path.token())
        assertEquals(403, ask(next, path.token(), ok).first)
        ask(next, next.token(), ok)
        time += PhoneRemote.PAIRED_FOR_MS
        // On the TV the screen's thread ends it, after the request got its answer.
        screenBusy = true
        assertEquals(403, ask(next, next.token(), ok).first)
        waiting.forEach { it() }
        remote.hideCode()
        assertFalse(remote.paired.value)
        assertNull(remote.path())
        remote.appShown()
        assertNull(remote.path())
    }

    @Test
    fun `more than twenty presses in a second are dropped`() {
        val path = remote.showCode()!!
        repeat(25) { ask(path, path.token(), ok) }
        assertEquals(20, seen.size)
        time += 1_000
        ask(path, path.token(), ok)
        assertEquals(21, seen.size)
    }

    @Test
    fun `text only searches, and only a title search shows can be opened, never over a film or the profiles`() {
        val path = remote.showCode()!!
        fun act(body: String) = ask(path, path.token(), body).second
        remote.shown = listOf(RemoteTitle("movie", "tt1", "Dune", "2021"))
        assertTrue("true" in act("""{"do":"text","value":"dune"}"""))
        assertTrue("true" in act("""{"do":"open","type":"movie","id":"tt1"}"""))
        assertTrue("false" in act("""{"do":"open","type":"movie","id":"tt-not-for-kids"}"""))
        mayLeave = false
        assertTrue("false" in act("""{"do":"text","value":"dune"}"""))
        assertTrue("false" in act("""{"do":"open","type":"movie","id":"tt1"}"""))
        assertEquals(listOf("search dune", "open tt1"), seen)
        assertTrue("Dune" in ask(path, path.token(), uri = "/api/titles").second)
    }

    @Test
    fun `play and seek reach the player, and say so when nothing plays`() {
        val path = remote.showCode()!!
        assertTrue("false" in ask(path, path.token(), """{"do":"playPause"}""").second)
        remote.player = object : RemotePlayer {
            override fun playPause() { seen += "play" }
            override fun seekBy(seconds: Int) { seen += "seek $seconds" }
        }
        ask(path, path.token(), """{"do":"playPause"}""")
        ask(path, path.token(), """{"do":"seek","seconds":-10}""")
        assertEquals(listOf("play", "seek -10"), seen)
    }
}

class RemoteCommandsTest {
    @Test
    fun `known commands are read`() {
        assertEquals(RemoteCommand.Key(RemoteKey.BACK), parseRemoteCommand("""{"do":"key","key":"BACK"}"""))
        assertEquals(RemoteCommand.Seek(30), parseRemoteCommand("""{"do":"seek","seconds":30}"""))
        assertEquals(RemoteCommand.PlayPause, parseRemoteCommand("""{"do":"playPause"}"""))
        assertEquals(RemoteCommand.Text("the wire"), parseRemoteCommand("""{"do":"text","value":" the\nwire "}"""))
        assertEquals(RemoteCommand.OpenTitle("series", "tmdb:5"), parseRemoteCommand("""{"do":"open","type":"series","id":"tmdb:5"}"""))
    }

    @Test
    fun `anything else, or anything too big, is nothing`() {
        listOf(
            "", "[]", "null", "7", "{", "{}", """{"do":"install"}""", """{"do":7}""", """{"do":"key"}""", """{"do":"key","key":"HOME"}""",
            """{"do":"seek"}""", """{"do":"seek","seconds":99999}""", """{"do":"seek","seconds":0}""", """{"do":"text","value":"  "}""",
            """{"do":"text","value":"${"a".repeat(121)}"}""", """{"do":"text","value":{"a":1}}""", """{"do":"open","id":"tt1"}""",
            """{"do":"playPause","x":"${"a".repeat(1_100)}"}"""
        ).forEach { assertNull(it, parseRemoteCommand(it)) }
    }
}
