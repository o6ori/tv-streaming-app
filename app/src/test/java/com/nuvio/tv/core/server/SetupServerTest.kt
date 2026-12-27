package com.nuvio.tv.core.server

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

private const val KEY = "all-debrid-SECRET-987"

class SetupServerTest {
    private val received = mutableListOf<String>()
    private val actions = object : SetupActions {
        override fun state() = SetupState(
            services = listOf(SetupService("alldebrid", "AllDebrid", true)),
            addons = listOf("Cinemeta"),
            sports = listOf("My list"),
            hasTmdbKey = true,
            backups = listOf(SetupBackup("7", "backup.json"))
        )
        override fun connectService(id: String, key: String) = SetupAnswer.SAVED.also { received += "$id=$key" }
        override fun saveTmdbKey(key: String) = SetupAnswer.WRONG_SHAPE.also { received += key }
        override fun saveScoresKey(key: String) = SetupAnswer.SAVED.also { received += "scores $key" }
        override fun saveWarningsKey(key: String) = SetupAnswer.SAVED.also { received += "warnings $key" }
        override fun saveTrackerApp(service: String, id: String) = SetupAnswer.SAVED.also { received += "$service $id" }
        override fun signInToAniList(token: String) = SetupAnswer.SAVED.also { received += "anilist $token" }
        override fun openLink(link: String) = SetupAnswer.ASK_ON_TV.also { received += link }
        override fun saveGamesKey(key: String) = SetupAnswer.SAVED.also { received += "games $key" }
        override fun addSportsLink(link: String) = SetupAnswer.SAVED.also { received += "sports $link" }
        override fun addonAnswer() = SetupAnswer.NOT_ADDED
        override fun backup(id: String) = "the backup".toByteArray()
        override fun removePin(key: String) = SetupAnswer.NOT_THE_KEY.also { received += key }
        override fun report() = "the \"report\""
        override fun restore(text: String) = SetupAnswer.CHECK_TV.also { received += text }
    }
    private var sender = "192.168.1.20"
    private var server = open(SetupSection.entries.toSet())
    private val token get() = server.path.substringAfter("t=")

    private fun open(sections: Set<SetupSection>) = SetupServer.start(
        sections, { shown, token -> "<html>$shown $token</html>" }, actions,
        firstPort = java.net.ServerSocket(0).use { it.localPort }, senderOf = { sender }
    )!!

    @After
    fun stop() = server.stop()

    private fun call(path: String, token: String? = null, body: String? = null): Pair<Int, String> {
        val connection = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
        token?.let { connection.setRequestProperty(SetupServer.TOKEN_HEADER, it) }
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = connection.responseCode
        return code to (if (code < 400) connection.inputStream else connection.errorStream).bufferedReader().readText()
    }

    @Test
    fun `nothing answers without the token from the code`() {
        listOf("/", "/?t=wrong", "/?t=", "/api/state", "/api/addon", "/api/report", "/backup/7", "/backup/7?t=wrong").forEach { path ->
            assertEquals(path, 403, call(path).first)
            assertEquals(path, 403, call(path, "wrong").first)
        }
        listOf("/api/service", "/api/tmdb", "/api/link", "/api/restore", "/api/pin").forEach { path ->
            assertEquals(path, 403, call(path, body = """{"id":"alldebrid","key":"$KEY","link":"x"}""").first)
            assertEquals(path, 403, call(path, "wrong", """{"id":"alldebrid","key":"$KEY","link":"x"}""").first)
        }
        assertTrue(received.isEmpty())
    }

    @Test
    fun `from outside the home network the right code is not enough`() {
        sender = "8.8.8.8"
        assertEquals(403, call("/?t=$token").first)
        assertEquals(403, call("/api/tmdb", token, """{"key":"$KEY"}""").first)
        assertTrue(received.isEmpty())
        sender = "192.168.1.20"
        assertEquals(200, call("/?t=$token").first)
    }

    @Test
    fun `the page opens with the token and works`() {
        assertEquals(200, call(server.path.substringAfter(server.listeningPort.toString())).first)
        assertEquals("""{"answer":"SAVED"}""", call("/api/service", token, """{"id":"alldebrid","key":" $KEY "}""").second)
        assertEquals("""{"answer":"ASK_ON_TV"}""", call("/api/link", token, """{"link":"https://a.example/manifest.json"}""").second)
        assertEquals("""{"answer":"SAVED"}""", call("/api/sports", token, """{"link":"https://l.example/m3u"}""").second)
        assertEquals("""{"answer":"NOT_ADDED"}""", call("/api/addon", token).second)
        assertEquals("the backup", call("/backup/7?t=$token").second)
        assertEquals("""{"answer":"CHECK_TV"}""", call("/api/restore", token, "{}").second)
        assertEquals(listOf("alldebrid=$KEY", "https://a.example/manifest.json", "sports https://l.example/m3u", "{}"), received)
    }

    @Test
    fun `Trakt and Simkl are set up with the id alone`() {
        listOf("trakt", "simkl").forEach {
            assertEquals("""{"answer":"SAVED"}""", call("/api/tracker", token, """{"service":"$it","id":"$KEY"}""").second)
        }
        assertEquals(listOf("trakt $KEY", "simkl $KEY"), received)
    }

    @Test
    fun `the report is shown on the phone and nothing takes one in`() {
        assertEquals("""{"report":"the \"report\""}""", call("/api/report", token).second)
        assertTrue(call("/api/report", token, "{}").first >= 400)
        server.stop()
        server = open(setOf(SetupSection.BACKUP))
        assertEquals(404, call("/api/report", token).first)
    }

    @Test
    fun `the state holds names and never a key`() {
        call("/api/service", token, """{"id":"alldebrid","key":"$KEY"}""")
        val (code, body) = call("/api/state", token)
        assertEquals(200, code)
        assertTrue(body.contains("AllDebrid"))
        assertFalse(body.contains(KEY))
    }

    @Test
    fun `a part that is not shown cannot be used`() {
        server.stop()
        server = open(setOf(SetupSection.TMDB))
        assertEquals(404, call("/api/service", token, """{"id":"alldebrid","key":"$KEY"}""").first)
        assertEquals(404, call("/api/restore", token, "{}").first)
        assertEquals(404, call("/backup/7?t=$token").first)
        assertFalse(call("/api/state", token).second.contains("Cinemeta"))
        assertTrue(received.isEmpty())
    }

    @Test
    fun `broken and oversized bodies are refused and the next request still works`() {
        assertEquals(400, call("/api/tmdb", token, "not json").first)
        assertEquals(400, call("/api/tmdb", token, """{"key":"   "}""").first)
        assertEquals(400, call("/api/tmdb", token, "x".repeat(20_000)).first)
        assertEquals("""{"answer":"WRONG_SHAPE"}""", call("/api/tmdb", token, """{"key":"abc"}""").second)
    }

    @Test
    fun `each opening has its own token`() {
        val first = token
        server.stop()
        server = open(SetupSection.entries.toSet())
        assertFalse(first == token)
        assertEquals(403, call("/?t=$first").first)
    }
}
