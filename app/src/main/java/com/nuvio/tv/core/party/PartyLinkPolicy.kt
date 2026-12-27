package com.nuvio.tv.core.party

import java.net.URI

/** Decides whether a stream link may be passed to guests. Anything tied to an account or to this device is not. */
object PartyLinkPolicy {
    private val ACCOUNT_MARKERS = listOf(
        "debrid", "deepbrid", "linksnappy", "premiumize", "energycdn", "tb-cdn", "torbox", "offcloud", "pikpak", "put.io", "putio", "easynews", "rdeb.io",
        "api_key", "apikey", "x-emby-token", "x-plex-token", "access_token", "/emby/", "password=",
    )

    /** What addons call live channels and games. Their links are personal, and "tv" is one of the names. */
    private val LIVE_TYPES = setOf("channel", "tv", "events", "sports", "live")
    private val KEY_NAMES = setOf("token", "key", "auth", "user", "username", "pass", "passwd", "password", "secret", "session")
    private val UUID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    private val TV_SIGN_IN = Regex("(/(live|movie|series))?/[^/]+/[^/]+/\\d+(\\.\\w+)?")
    private const val RANDOM_FROM = 16
    private const val RANDOM_CASE_CHANGES = 3

    fun isShareable(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase()?.trim('[', ']') ?: return false
        if (isLocalHost(host)) return false
        val lowered = url.lowercase()
        return ACCOUNT_MARKERS.none { it in lowered } && !holdsKey(uri)
    }

    /** The same for a link that plays a title of [contentType]. */
    fun isShareable(url: String?, contentType: String?): Boolean =
        contentType?.lowercase() !in LIVE_TYPES && isShareable(url)

    /** Addons put keys and sign-ins into the address itself, as a long random piece, a named value or /name/password/number. */
    private fun holdsKey(uri: URI): Boolean {
        val pieces = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val values = uri.query.orEmpty().split('&').filter { it.isNotEmpty() }
        return pieces.dropLast(1).any(::looksRandom) || pieces.lastOrNull()?.let { '.' !in it && looksRandom(it) } == true ||
            values.any { it.substringBefore('=').lowercase() in KEY_NAMES || looksRandom(it.substringAfter('=', "")) } ||
            TV_SIGN_IN.matches(uri.path.orEmpty())
    }

    private fun looksRandom(piece: String): Boolean = UUID.containsMatchIn(piece) ||
        piece.split('-', '_', '.', '=', '|', ',', ' ').any { word ->
            word.length >= RANDOM_FROM && word.any(Char::isLetter) &&
                (word.any(Char::isDigit) || word.zipWithNext().count { (a, b) -> a.isLowerCase() && b.isUpperCase() } >= RANDOM_CASE_CHANGES)
        }

    private fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host == "::1" || !host.contains('.') && !host.contains(':')) return true
        val parts = host.split('.').map { it.toIntOrNull() }
        if (parts.size == 4 && parts.all { it != null && it in 0..255 }) {
            val a = parts[0]!!
            val b = parts[1]!!
            return a == 10 || a == 127 || a == 0 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
                (a == 169 && b == 254) || (a == 100 && b in 64..127)
        }
        return host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")
    }
}
