package com.nuvio.tv.ui.opening

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Where a light falls, on a stage of 1920 x 1080. */
internal data class Spot(val x: Float, val y: Float)

/**
 * The start of the app as numbers: two spotlights find the name, meet, and wait there until a page stands behind them;
 * then the light widens onto that page. Seconds throughout. The LG app draws the same in curtain-opening.js: change both.
 */
internal object SpotlightTimeline {
    const val Width = 1920f
    const val Height = 1080f

    /** The lights have met; from here the show only waits. */
    const val Hold = 1.9f
    const val Opening = 0.85f

    /** How long a page may stay away before the light opens all the same. */
    const val LongestWaitMs = 10_000L
    const val SkipMs = 200L

    private val lampsOn = floatArrayOf(0.10f, 0.32f)

    /** The moment on the show's own clock: it stands still at [Hold] until it is [opened] seconds into the opening. */
    fun clock(since: Float, opened: Float): Float = if (opened > 0f) Hold + opened else min(since, Hold)

    fun lamp(index: Int, t: Float): Float {
        val at = lampsOn[index]
        return if (t > at) min(1f, 0.35f + part(t, at, at + 0.1f)) else 0f
    }

    fun merge(t: Float): Float = smooth(part(t, 1.3f, 1.65f))

    fun size(t: Float): Float = mix(250f, 640f, merge(t))

    fun spot(index: Int, t: Float): Spot {
        val p = smooth(part(t, 0.45f, 1.35f))
        val merge = merge(t)
        val middle = Height / 2
        val swing = sin(p * 3.14f) * (1 - merge)
        return if (index == 0) Spot(
            mix(mix(430f, 1180f, sin(p * PI.toFloat() / 2)), Width / 2, merge) + swing * 120f,
            mix(middle - 70f + 90f * sin(p * 3.1f), middle, merge)
        ) else Spot(
            mix(mix(1500f, 740f, p), Width / 2, merge) - swing * 150f,
            mix(middle + 60f - 80f * sin(p * 2.6f), middle, merge)
        )
    }

    /** How strong the lights still are while the page appears. */
    fun lights(t: Float): Float = 1f - part(t, 1.95f, 2.3f)

    fun name(t: Float): Float = 1f - part(t, 1.92f, 2.12f)

    /** How far the light has widened, 0 to 1. */
    fun open(t: Float): Float = part(t, 1.98f, 2.7f)

    fun openRadius(open: Float): Float = mix(330f, 1600f, open * open * (1.6f - 0.6f * open))

    /** When the light may open: never before the lights have met. */
    fun opensAtMs(startedAtMs: Long, nowMs: Long): Long = max(nowMs, startedAtMs + (Hold * 1000).toLong())

    fun part(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)
    fun mix(a: Float, b: Float, p: Float): Float = a + (b - a) * p
    fun smooth(p: Float): Float = if (p < 0.5f) 4 * p * p * p else 1 - (-2 * p + 2).pow(3) / 2
    fun soon(p: Float): Float = 1 - (1 - p).pow(3)
}
