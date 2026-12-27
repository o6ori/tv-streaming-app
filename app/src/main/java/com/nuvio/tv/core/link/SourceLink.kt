package com.nuvio.tv.core.link

import java.net.URI

/** What a link that somebody typed or pasted turns out to be. */
sealed interface SourceLink {
    /** [url] is the addon's manifest. */
    data class Addon(val url: String) : SourceLink

    data class Direct(val url: String) : SourceLink

    data class Rejected(val reason: LinkProblem) : SourceLink
}

enum class LinkProblem { EMPTY, NOT_A_LINK, UNSUPPORTED_TYPE, TORRENT }

private val SCHEME = Regex("""^([A-Za-z][A-Za-z0-9+.\-]*)://""")

// "javascript:x" and "magnet:?x" carry a scheme; "192.168.1.20:8080/x" and "host:80" carry a port.
private val BARE_SCHEME = Regex("""^([A-Za-z][A-Za-z0-9+\-]*):(?!\d)""")
private val ADDON_SCHEMES = setOf("stremio", "nuvio", "streamapp")
private const val MANIFEST = "/manifest.json"
private const val CONFIGURE = "/configure"

/** Reads [url] although it carries characters that a strict reader refuses; addons write their settings with "|" and "{". */
internal fun linkUri(url: String): URI? {
    val path = pathStart(url)
    val readable = url.substring(0, path) + url.substring(path).map { if (it in LOOSE) "%%%02X".format(it.code) else it.toString() }.joinToString("")
    return runCatching { URI(readable) }.getOrNull()
}

private const val LOOSE = "|{}[]\"<>\\^` "

private fun pathStart(url: String): Int =
    url.indexOfAny(charArrayOf('/', '?', '#'), startIndex = url.indexOf("://").let { if (it < 0) 0 else it + 3 }).let { if (it < 0) url.length else it }

private fun String.spacesEncoded(): String = pathStart(this).let { substring(0, it) + substring(it).replace(" ", "%20") }

fun normalizeSourceLink(raw: String): SourceLink {
    val text = raw.trim()
    if (text.isEmpty()) return SourceLink.Rejected(LinkProblem.EMPTY)

    val withSlashes = SCHEME.find(text)
    val scheme = (withSlashes ?: BARE_SCHEME.find(text))?.groupValues?.get(1)?.lowercase()
    if (scheme == "magnet") return SourceLink.Rejected(LinkProblem.TORRENT)
    if (scheme != null && scheme != "http" && scheme != "https" && scheme !in ADDON_SCHEMES) {
        return SourceLink.Rejected(LinkProblem.UNSUPPORTED_TYPE)
    }
    val rest = text.substring(withSlashes?.value?.length ?: 0)
    val url = ((if (scheme == "http") "http://" else "https://") + rest).spacesEncoded()
    val host = linkUri(url)?.host
    if (host.isNullOrEmpty() || (withSlashes == null && '.' !in host)) return SourceLink.Rejected(LinkProblem.NOT_A_LINK)

    val query = url.substringBefore('#').substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
    val page = url.substringBefore('#').substringBefore('?').trimEnd('/')
    return when {
        page.endsWith(MANIFEST) -> SourceLink.Addon(page + query)
        page.endsWith(CONFIGURE) -> SourceLink.Addon(page.removeSuffix(CONFIGURE) + MANIFEST + query)
        scheme in ADDON_SCHEMES -> SourceLink.Addon(page + MANIFEST + query)
        else -> SourceLink.Direct(url)
    }
}

/** The address an addon is saved under, or null when [raw] can't be one. Its plain address works as well as its manifest. */
fun addonBaseUrl(raw: String): String? = when (val link = normalizeSourceLink(raw)) {
    is SourceLink.Addon -> link.url.removeSuffix(MANIFEST)
    is SourceLink.Direct -> link.url.trimEnd('/')
    is SourceLink.Rejected -> null
}

private val VIDEO_ENDINGS = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "m2ts", "m3u8", "mpd", "wmv", "flv")

private fun lastPathPart(url: String): String =
    url.substringBefore('#').substringBefore('?').substringAfter("://").substringAfter('/', "").trimEnd('/').substringAfterLast('/')

/** The address to play when the link says by its ending that it is a video, otherwise null. */
fun videoLink(raw: String): String? = (normalizeSourceLink(raw) as? SourceLink.Direct)?.url
    ?.takeIf { lastPathPart(it).substringAfterLast('.', "").lowercase() in VIDEO_ENDINGS }

/** What to call a pasted video: its file name, made readable, or else the site it comes from. */
fun linkTitle(url: String): String {
    val file = lastPathPart(url)
    val name = runCatching { java.net.URLDecoder.decode(file.replace("+", "%2B"), "UTF-8") }.getOrDefault(file)
    val ending = name.substringAfterLast('.', "").lowercase()
    val readable = name.removeSuffix(".${name.substringAfterLast('.', "")}").takeIf { ending in VIDEO_ENDINGS }
        ?.replace(Regex("[._]+"), " ")?.trim()
    return readable?.takeIf { it.isNotEmpty() } ?: linkUri(url)?.host?.removePrefix("www.").orEmpty()
}
