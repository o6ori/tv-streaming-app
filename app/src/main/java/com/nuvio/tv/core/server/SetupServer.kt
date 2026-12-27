package com.nuvio.tv.core.server

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.nuvio.tv.core.backup.BackupFiles
import fi.iki.elonen.NanoHTTPD
import java.security.SecureRandom

/** The parts the phone page can show; each TV screen opens the ones it is about. */
enum class SetupSection {
    SERVICES, LINKS, SPORTS, GAMES, TMDB, SCORES, WARNINGS, TRACKERS, ANILIST, BACKUP,

    /** The problem report, to read and pass on; only ever alone, opened from Settings. */
    REPORT,

    /** Taking away a forgotten profile PIN; only ever alone, opened from the page that asks for it. */
    PIN
}

/** What the phone is told after it sent something. The page has a sentence for each. */
enum class SetupAnswer {
    SAVED,

    /** The key works, but the service says that the account is a free one. */
    SAVED_NO_PAID_PLAN,
    REFUSED,
    UNREACHABLE,
    WRONG_SHAPE,
    NOT_A_LINK,
    NOT_AN_ADDON,
    NOT_SPORTS,
    TORRENT,
    PLAYING,
    ASK_ON_TV,
    ADDED,
    NOT_ADDED,
    CHECK_TV,
    PIN_REMOVED,
    NOT_THE_KEY,
    NOT_A_BACKUP
}

data class SetupService(val id: String, val name: String, val connected: Boolean)
data class SetupBackup(val id: String, val name: String)

/** Names and yes or no, never a key and never an address: addon addresses often hold a key. */
data class SetupState(
    val services: List<SetupService> = emptyList(),
    val addons: List<String> = emptyList(),
    val sports: List<String> = emptyList(),
    val hasGamesKey: Boolean = false,
    val hasTmdbKey: Boolean = false,
    val hasScoresKey: Boolean = false,
    val hasWarningsKey: Boolean = false,
    val hasTraktApp: Boolean = false,
    val hasSimklApp: Boolean = false,
    val hasAniList: Boolean = false,
    val backups: List<SetupBackup> = emptyList()
)

/** What the page can do on the TV. Called on the server's own threads, which may wait. */
interface SetupActions {
    fun state(): SetupState
    fun connectService(id: String, key: String): SetupAnswer
    fun saveTmdbKey(key: String): SetupAnswer
    fun saveGamesKey(key: String): SetupAnswer
    fun saveScoresKey(key: String): SetupAnswer
    fun saveWarningsKey(key: String): SetupAnswer

    /** The ids the services gave the app when its owner registered it; Simkl has no [secret]. */
    fun saveTrackerApp(service: String, id: String): SetupAnswer

    fun signInToAniList(token: String): SetupAnswer

    /** An addon's address, which is added once the TV says OK, or a video link, which plays. */
    fun openLink(link: String): SetupAnswer

    /** An addon, a list of channels or a stream, for the Sports page only. */
    fun addSportsLink(link: String): SetupAnswer

    /** How the question that [openLink] put on the TV was answered: [SetupAnswer.ASK_ON_TV] until it is. */
    fun addonAnswer(): SetupAnswer
    fun backup(id: String): ByteArray?
    fun restore(text: String): SetupAnswer

    /** The report in plain words, cleaned. It goes to this phone and nowhere else. */
    fun report(): String

    /** [key] is one this TV already has in full, which nobody can read off its screens. */
    fun removePin(key: String): SetupAnswer
}

/**
 * The one phone page for setting the TV up. It runs only while its code is on the TV, and every request needs the
 * token in that code, so another device on the network can neither read nor change anything.
 */
class SetupServer private constructor(
    private val sections: Set<SetupSection>,
    private val token: String,
    private val page: (Set<SetupSection>, String) -> String,
    private val actions: SetupActions,
    port: Int,
    private val senderOf: (IHTTPSession) -> String?
) : NanoHTTPD(port) {
    private val gson = Gson()

    /** What the code on the TV holds, after the address of the TV. */
    val path: String get() = ":$listeningPort/?t=$token"

    override fun serve(session: IHTTPSession): Response {
        if (!fromHome(senderOf(session))) return plain(Response.Status.FORBIDDEN, "Only from the same network")
        val opening = session.method == Method.GET && (session.uri == "/" || session.uri.startsWith(BACKUP_PATH))
        val given = if (opening) session.parameters["t"]?.firstOrNull() else session.headers[TOKEN_HEADER]
        if (given != token) return plain(Response.Status.FORBIDDEN, "Scan the code on the TV again")
        return when (session.method) {
            Method.GET -> when {
                session.uri == "/" -> answer("text/html; charset=utf-8", page(sections, token))
                session.uri == "/api/state" -> json(gson.toJson(shown(actions.state())))
                session.uri == "/api/addon" && SetupSection.LINKS in sections -> json(actions.addonAnswer())
                session.uri == "/api/report" && SetupSection.REPORT in sections -> json(gson.toJson(mapOf("report" to actions.report())))
                session.uri.startsWith(BACKUP_PATH) && SetupSection.BACKUP in sections -> download(session.uri.removePrefix(BACKUP_PATH))
                else -> notFound()
            }
            Method.POST -> post(session)
            else -> notFound()
        }
    }

    private fun post(session: IHTTPSession): Response {
        val section = POSTS[session.uri]?.takeIf { it in sections } ?: return notFound()
        val body = body(session, if (section == SetupSection.BACKUP) MAX_BACKUP_BYTES else MAX_BODY_BYTES) ?: return badRequest()
        if (section == SetupSection.BACKUP) return json(actions.restore(body))
        val sent = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: return badRequest()
        return when (section) {
            SetupSection.SERVICES -> {
                val key = sent.text("key") ?: return badRequest()
                json(actions.connectService(sent.text("id") ?: return badRequest(), key))
            }
            SetupSection.PIN -> json(actions.removePin(sent.text("key") ?: return badRequest()))
            SetupSection.TMDB -> json(actions.saveTmdbKey(sent.text("key") ?: return badRequest()))
            SetupSection.GAMES -> json(actions.saveGamesKey(sent.text("key") ?: return badRequest()))
            SetupSection.SCORES -> json(actions.saveScoresKey(sent.text("key") ?: return badRequest()))
            SetupSection.WARNINGS -> json(actions.saveWarningsKey(sent.text("key") ?: return badRequest()))
            SetupSection.TRACKERS -> json(
                actions.saveTrackerApp(sent.text("service") ?: return badRequest(), sent.text("id").orEmpty())
            )
            SetupSection.ANILIST -> json(actions.signInToAniList(sent.text("token") ?: return badRequest()))
            SetupSection.SPORTS -> json(actions.addSportsLink(sent.text("link") ?: return badRequest()))
            SetupSection.LINKS -> json(actions.openLink(sent.text("link") ?: return badRequest()))
            SetupSection.BACKUP, SetupSection.REPORT -> badRequest()
        }
    }

    private fun shown(state: SetupState) = SetupState(
        services = state.services.takeIf { SetupSection.SERVICES in sections }.orEmpty(),
        addons = state.addons.takeIf { SetupSection.LINKS in sections }.orEmpty(),
        sports = state.sports.takeIf { SetupSection.SPORTS in sections }.orEmpty(),
        hasGamesKey = SetupSection.GAMES in sections && state.hasGamesKey,
        hasTmdbKey = SetupSection.TMDB in sections && state.hasTmdbKey,
        hasScoresKey = SetupSection.SCORES in sections && state.hasScoresKey,
        hasWarningsKey = SetupSection.WARNINGS in sections && state.hasWarningsKey,
        hasTraktApp = SetupSection.TRACKERS in sections && state.hasTraktApp,
        hasSimklApp = SetupSection.TRACKERS in sections && state.hasSimklApp,
        hasAniList = SetupSection.ANILIST in sections && state.hasAniList,
        backups = state.backups.takeIf { SetupSection.BACKUP in sections }.orEmpty()
    )

    private fun download(id: String): Response {
        val name = actions.state().backups.firstOrNull { it.id == id }?.name ?: return notFound()
        val bytes = actions.backup(id) ?: return notFound()
        return newFixedLengthResponse(Response.Status.OK, BackupFiles.MIME, bytes.inputStream(), bytes.size.toLong()).apply {
            addHeader("Content-Disposition", "attachment; filename=\"${name.filter { it != '"' && it >= ' ' }}\"")
        }
    }

    private fun body(session: IHTTPSession, limit: Int): String? {
        val length = session.headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..limit } ?: return null
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = session.inputStream.read(bytes, read, length - read)
            if (count <= 0) return null
            read += count
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun JsonObject.text(name: String): String? =
        runCatching { get(name)?.asString }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun json(answer: SetupAnswer) = json("""{"answer":"${answer.name}"}""")
    private fun json(body: String) = answer("application/json; charset=utf-8", body)
    private fun answer(type: String, body: String): Response = newFixedLengthResponse(Response.Status.OK, type, body)
        .apply { addHeader("Cache-Control", "no-store") }

    private fun notFound() = plain(Response.Status.NOT_FOUND, "Not found")
    private fun badRequest() = plain(Response.Status.BAD_REQUEST, "Bad request")

    /** A refused request's body may be unread, and would be taken for the next request on the same connection. */
    private fun plain(status: Response.Status, text: String): Response =
        newFixedLengthResponse(status, MIME_PLAINTEXT, text).apply { addHeader("connection", "close") }

    companion object {
        const val TOKEN_HEADER = "x-setup-token"
        private const val BACKUP_PATH = "/backup/"
        private const val MAX_BODY_BYTES = 16 * 1024
        private const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
        private const val FIRST_PORT = 8113
        private const val PORTS = 10

        private val POSTS = mapOf(
            "/api/service" to SetupSection.SERVICES,
            "/api/tmdb" to SetupSection.TMDB,
            "/api/games" to SetupSection.GAMES,
            "/api/scores" to SetupSection.SCORES,
            "/api/warnings" to SetupSection.WARNINGS,
            "/api/tracker" to SetupSection.TRACKERS,
            "/api/anilist" to SetupSection.ANILIST,
            "/api/pin" to SetupSection.PIN,
            "/api/link" to SetupSection.LINKS,
            "/api/sports" to SetupSection.SPORTS,
            "/api/restore" to SetupSection.BACKUP
        )

        // Short enough to type from the screen by a person whose phone does not scan it.
        private fun newToken(): String = ByteArray(5).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

        fun start(
            sections: Set<SetupSection>,
            page: (Set<SetupSection>, String) -> String,
            actions: SetupActions,
            firstPort: Int = FIRST_PORT,
            senderOf: (IHTTPSession) -> String? = { it.remoteIpAddress }
        ): SetupServer? {
            val token = newToken()
            for (port in firstPort until firstPort + PORTS) {
                val server = SetupServer(sections, token, page, actions, port, senderOf)
                if (runCatching { server.start(SOCKET_READ_TIMEOUT, false) }.isSuccess) return server
            }
            return null
        }
    }
}
