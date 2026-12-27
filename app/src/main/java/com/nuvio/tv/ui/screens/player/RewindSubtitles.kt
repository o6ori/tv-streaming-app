package com.nuvio.tv.ui.screens.player

/**
 * "What did they say?": a short jump back shows subtitles until the spot it began at is passed again.
 * This only decides; the controller does the switching and never remembers it as the viewer's choice.
 */
internal class RewindSubtitles {
    private var untilMs: Long? = null
    private var stream: String? = null

    /** True when subtitles should come on for this jump. */
    fun onSeek(fromMs: Long, toMs: Long, subtitlesOn: Boolean, enabled: Boolean, stream: String): Boolean {
        val back = fromMs - toMs
        val until = untilMs?.takeIf { this.stream == stream }
        if (until != null) {
            // Too far back for a missed line: the next position ends it.
            if (until - toMs > MAX_BACK_MS) untilMs = 0L
            return false
        }
        if (!enabled || subtitlesOn || back < MIN_BACK_MS || back > MAX_BACK_MS) return false
        untilMs = fromMs
        this.stream = stream
        return true
    }

    /** True once, when the subtitles this turned on should go off again. */
    fun onPosition(positionMs: Long, stream: String): Boolean {
        val until = untilMs ?: return false
        if (this.stream != stream) {
            cancel()
            return false
        }
        if (positionMs < until) return false
        cancel()
        return true
    }

    /** The viewer chose subtitles, or their absence: that stands. */
    fun cancel() {
        untilMs = null
        stream = null
    }

    private companion object {
        const val MIN_BACK_MS = 1_000L
        const val MAX_BACK_MS = 60_000L
    }
}
