package com.nuvio.tv.core.sports

import com.nuvio.tv.domain.model.ProxyHeaders
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints

data class LiveLink(val url: String, val name: String, val headers: Map<String, String> = emptyMap()) {
    override fun toString() = "LiveLink($name)"
}

/** Something live to play and everything that may show it, the best first. */
data class LiveRequest(val title: String, val links: List<LiveLink>) {
    fun streams(): List<Stream> = links.map { link ->
        Stream(
            name = link.name, title = null, description = null, url = link.url, ytId = null, infoHash = null, fileIdx = null,
            externalUrl = null, addonName = title, addonLogo = null,
            behaviorHints = StreamBehaviorHints(
                notWebReady = null, bingeGroup = null, countryWhitelist = null,
                proxyHeaders = link.headers.takeIf { it.isNotEmpty() }?.let { ProxyHeaders(request = it, response = null) }
            )
        )
    }
}

/** What the Sports page last opened, for the player to go on with when a link fails. */
object LiveRequests {
    /** The type the player gets for all of them: live, whatever the address looks like. */
    const val TYPE = "sports"

    @Volatile private var last: LiveRequest? = null

    /** The two games opened to be watched together. */
    @Volatile var two: List<LiveRequest> = emptyList()
        private set

    fun open(request: LiveRequest) {
        last = request
    }

    fun openTwo(first: LiveRequest, second: LiveRequest) {
        two = listOf(first, second)
    }

    /** What the last one and its links are called, for a report to leave out. */
    fun openedNames(): List<String> = (two + listOfNotNull(last)).flatMap { request -> listOf(request.title) + request.links.map { it.name } }.distinct()

    fun startingWith(url: String): LiveRequest? = last?.takeIf { request -> request.links.any { it.url == url } }
}
