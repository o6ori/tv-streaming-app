package com.nuvio.tv.core.build

/**
 * What this app deliberately does without. The base it was built from can do all of these; they stay switched off here,
 * and every entry point asks this object rather than keeping a rule of its own.
 */
object AppScope {
    /** Plex, Jellyfin, Emby and Silo servers. Everything plays from a debrid service or a link. */
    const val MEDIA_SERVERS = false

    /** The built-in Usenet engine. */
    const val USENET = false

    /** Torrenting on the TV itself. A torrent result plays only through a debrid service. */
    const val P2P = false

    /** Downloaded code that finds streams. */
    const val PLUGINS = false

    /** An online account and its sync. Everything is kept on the TV. */
    const val CLOUD_ACCOUNT = false

    /** Watching together: this app's own parties, encrypted, over public relays. */
    const val WATCH_PARTY = true

    /** Parties with users of the Nuvio apps, which run through Nuvio's server. */
    const val NUVIO_PARTIES = false

    /** The line of quality badges (1080p, Dolby, 5.1) over the film while the player's buttons show. */
    const val PLAYER_QUALITY_LINE = false

    /** The Calendar page, its reminders, its Home row and its settings. */
    const val CALENDAR = false
}
