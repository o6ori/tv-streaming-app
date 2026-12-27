package com.nuvio.tv.core.server

import com.google.gson.Gson
import fi.iki.elonen.NanoHTTPD
import java.net.Inet6Address
import java.net.InetAddress

/** A title the search page shows now, for the phone to pick from. */
data class RemoteTitle(val type: String, val id: String, val name: String, val year: String)

interface RemoteActions {
    /** False when nothing on the TV could take it, such as a pause with nothing playing. */
    fun run(command: RemoteCommand): Boolean
    fun titles(): List<RemoteTitle>

    /** A phone with the right code was here. False when its time is over. */
    fun heardFrom(): Boolean
}

/**
 * Takes the remote's presses from a paired phone. Every request needs the token from the code on the TV and must come
 * from the same home network.
 */
class RemoteServer internal constructor(
    private val token: String,
    private val page: () -> String,
    private val actions: RemoteActions,
    port: Int,
    private val now: () -> Long = System::currentTimeMillis,
    private val senderOf: (IHTTPSession) -> String? = { it.remoteIpAddress }
) : NanoHTTPD(port) {
    private val gson = Gson()
    private val lately = ArrayDeque<Long>()

    val path: String get() = ":$listeningPort/?t=$token"

    override fun serve(session: IHTTPSession): Response {
        if (!fromHome(senderOf(session))) return plain(Response.Status.FORBIDDEN, "Only from the same network")
        val given = if (session.method == Method.GET && session.uri == "/") session.parameters["t"]?.firstOrNull() else session.headers[TOKEN_HEADER]
        if (given != token || !actions.heardFrom()) return plain(Response.Status.FORBIDDEN, "Scan the code on the TV again")
        return when {
            session.method == Method.GET && session.uri == "/" -> answer("text/html; charset=utf-8", page())
            session.method == Method.GET && session.uri == "/api/titles" -> answer(JSON, gson.toJson(mapOf("titles" to actions.titles())))
            session.method == Method.POST && session.uri == "/api/do" -> command(session)
            else -> plain(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun command(session: IHTTPSession): Response {
        val length = session.headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..REMOTE_MAX_COMMAND * 4 }
            ?: return plain(Response.Status.BAD_REQUEST, "Bad request")
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = session.inputStream.read(bytes, read, length - read)
            if (count <= 0) return plain(Response.Status.BAD_REQUEST, "Bad request")
            read += count
        }
        if (!inTime()) return answer(JSON, """{"done":false}""")
        val command = parseRemoteCommand(String(bytes, Charsets.UTF_8)) ?: return plain(Response.Status.BAD_REQUEST, "Bad request")
        return answer(JSON, """{"done":${actions.run(command)}}""")
    }

    /** More presses in a second than a thumb can make are dropped, so nothing can flood the TV. */
    private fun inTime(): Boolean = synchronized(lately) {
        val time = now()
        while (lately.isNotEmpty() && time - lately.first() >= 1_000) lately.removeFirst()
        if (lately.size >= MAX_PER_SECOND) return false
        lately.addLast(time)
        true
    }

    private fun answer(type: String, body: String): Response =
        newFixedLengthResponse(Response.Status.OK, type, body).apply { addHeader("Cache-Control", "no-store") }

    private fun plain(status: Response.Status, text: String): Response =
        newFixedLengthResponse(status, MIME_PLAINTEXT, text).apply { addHeader("connection", "close") }

    companion object {
        const val TOKEN_HEADER = "x-remote-token"
        const val MAX_PER_SECOND = 20
        private const val JSON = "application/json; charset=utf-8"
        private const val FIRST_PORT = 8133
        private const val PORTS = 10

        /** Tries [preferred] first, so a page already open on the phone keeps working. */
        fun start(token: String, page: () -> String, actions: RemoteActions, preferred: Int? = null): RemoteServer? {
            for (port in listOfNotNull(preferred) + (FIRST_PORT until FIRST_PORT + PORTS)) {
                val server = RemoteServer(token, page, actions, port)
                if (runCatching { server.start(SOCKET_READ_TIMEOUT, false) }.isSuccess) return server
            }
            return null
        }
    }
}

/** Whether [address] is on a home network: the ranges no router passes on to the internet. */
internal fun fromHome(address: String?): Boolean {
    val plain = address?.substringBefore('%')?.takeIf { it.any { char -> char == ':' || char == '.' } } ?: return false
    // Numbers only: a name would be looked up on the internet.
    if (plain.any { it !in "0123456789abcdefABCDEF:." }) return false
    val parsed = runCatching { InetAddress.getByName(plain) }.getOrNull() ?: return false
    if (parsed.isLoopbackAddress || parsed.isSiteLocalAddress || parsed.isLinkLocalAddress) return true
    return parsed is Inet6Address && (parsed.address[0].toInt() and 0xFE) == 0xFC
}
