package com.nuvio.tv.ui.screens.player

import kotlin.math.exp

/**
 * One wait for a film, over all the pages it passes through. Nobody knows how long a source takes, so the line goes by
 * the time since the press: fast at first, ever slower, and never full before the picture is there.
 */
internal object LoadingWait {
    /** Without a cover for this long, the next one starts a new wait. */
    const val BREAK_MS = 1_500L

    /** From here on the cover says what it is waiting for. */
    const val LONG_MS = 12_000L

    private const val PACE_MS = 5_000f
    private const val MOST = 0.95f

    private var startedAt = 0L
    private var seenAt = Long.MIN_VALUE / 2

    fun elapsed(now: Long): Long {
        if (now - seenAt > BREAK_MS) startedAt = now
        seenAt = now
        return now - startedAt
    }

    fun fill(now: Long): Float = MOST * (1f - exp(-elapsed(now) / PACE_MS))

    fun isLong(now: Long): Boolean = elapsed(now) >= LONG_MS
}
