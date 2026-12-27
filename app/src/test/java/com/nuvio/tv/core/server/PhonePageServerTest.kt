package com.nuvio.tv.core.server

import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonePageServerTest {
    private val got = mutableListOf<String>()
    private val server = PhonePageServer.start({ "page $it" }, { null }, maxBytes = 10) { got += String(it); String(it) != "bad" }!!
    private val base = "http://127.0.0.1" + server.path.substringBefore("/")
    private val word = server.path.substringAfter("t=")

    @After
    fun stop() = server.stop()

    private fun get(path: String) = (URL(base + path).openConnection() as HttpURLConnection).responseCode

    private fun post(body: String, word: String?) = (URL("$base/send").openConnection() as HttpURLConnection).run {
        requestMethod = "POST"
        doOutput = true
        word?.let { setRequestProperty(PhonePageServer.WORD_HEADER, it) }
        outputStream.use { it.write(body.toByteArray()) }
        responseCode
    }

    @Test
    fun `the page opens with the word of its code only`() {
        assertEquals("page $word", URL("$base/?t=$word").readText())
        assertEquals(listOf(403, 403, 404), listOf(get("/"), get("/?t=0"), get("/other?t=$word")))
    }

    @Test
    fun `something is taken with the word, and not when it is too much or refused`() {
        assertEquals(listOf(403, 403, 200, 400, 400), listOf(post("no", null), post("no", "0"), post("dune", word), post("x".repeat(11), word), post("bad", word)))
        assertEquals(listOf("dune", "bad"), got)
        assertTrue(word.length == 32)
    }
}
