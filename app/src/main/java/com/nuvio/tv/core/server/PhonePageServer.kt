package com.nuvio.tv.core.server

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.security.SecureRandom

/**
 * One small page for a phone on the same network, with one thing to send back. It runs only while the TV shows its
 * code, and everything asks for the word in that code, so nobody else on the network can send anything.
 */
class PhonePageServer private constructor(
    private val word: String,
    private val page: String,
    private val logo: () -> ByteArray?,
    private val maxBytes: Int,
    private val onSent: (ByteArray) -> Boolean,
    port: Int
) : NanoHTTPD(port) {
    val path: String get() = ":$listeningPort/?t=$word"

    override fun serve(session: IHTTPSession): Response {
        val known = session.parameters["t"]?.firstOrNull() == word
        return when {
            session.method == Method.POST && session.uri == "/send" ->
                if (session.headers[WORD_HEADER] == word) sent(session) else refused(Response.Status.FORBIDDEN)
            session.method != Method.GET || !known -> refused(Response.Status.FORBIDDEN)
            session.uri == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page)
            session.uri == "/logo.png" -> logo()?.let {
                newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(it), it.size.toLong())
            } ?: refused(Response.Status.NOT_FOUND)
            else -> refused(Response.Status.NOT_FOUND)
        }
    }

    private fun sent(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toIntOrNull()
        if (length == null || length !in 0..maxBytes) return refused(Response.Status.BAD_REQUEST)
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val more = session.inputStream.read(bytes, read, length - read)
            if (more <= 0) return refused(Response.Status.BAD_REQUEST)
            read += more
        }
        return if (onSent(bytes)) newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "ok") else refused(Response.Status.BAD_REQUEST)
    }

    /** The body may be unread, and would be taken for the next request on the same connection. */
    private fun refused(status: Response.Status): Response =
        newFixedLengthResponse(status, MIME_PLAINTEXT, "Scan the code on the TV again").apply { addHeader("connection", "close") }

    companion object {
        const val WORD_HEADER = "x-page-word"
        private const val FIRST_PORT = 8113
        private const val PORTS = 10

        fun start(
            page: (word: String) -> String,
            logo: () -> ByteArray?,
            maxBytes: Int,
            onSent: (ByteArray) -> Boolean
        ): PhonePageServer? {
            val word = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            val html = page(word)
            for (port in FIRST_PORT until FIRST_PORT + PORTS) {
                runCatching { return PhonePageServer(word, html, logo, maxBytes, onSent, port).also { it.start(SOCKET_READ_TIMEOUT, true) } }
            }
            return null
        }
    }
}
