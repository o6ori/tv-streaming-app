package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedAnimationSpec
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** How long one step along or between the rows takes. */
internal const val ROW_GLIDE_MS = 260

/** The same way of slowing down as [rowGlideLeft], for glides that know their start and end. */
internal val RowGlideEasing = Easing { 1f - (1f - it) * (1f - it) }

private const val FIRST_FRAME_NANOS = 16_666_667L

/**
 * What is left of [left] after [ms]. The row slows down evenly, as a pushed thing does, and stops; how fast it goes
 * follows from what is left alone. That matters: Compose works a row's scroll out anew at every picture from where the
 * row is, so an ordinary curve starts over sixty times a second. It then jumps a third of the way in its first picture
 * and crawls through the last pixels for half a second.
 *
 * [step] is one card. With more to go than that it goes faster in proportion, so a held key does not outrun the row.
 */
internal fun rowGlideLeft(left: Float, step: Float, durationMs: Int, ms: Float): Float {
    var rest = abs(left)
    var time = ms
    if (rest > step) {
        val untilLastStep = durationMs / 2f * ln(rest / step)
        if (time < untilLastStep) return (if (left < 0f) -1f else 1f) * rest * exp(-2f * time / durationMs)
        rest = step
        time -= untilLastStep
    }
    val root = sqrt(rest) - sqrt(step) * time / durationMs
    return if (root <= 0f) 0f else (if (left < 0f) -1f else 1f) * root * root
}

/** [rowGlideLeft] as the curve of a row's scroll. */
internal class RowGlideSpec(private val step: Float, private val durationMs: Int) : AnimationSpec<Float> {
    override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<Float, V>): VectorizedAnimationSpec<V> =
        object : VectorizedAnimationSpec<V> {
            override val isInfinite = false

            private fun distance(initialValue: V, targetValue: V) =
                converter.convertFromVector(initialValue) - converter.convertFromVector(targetValue)

            override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V {
                // The scroll asks for "no time passed" in its first picture; moving in that one answers the press sooner.
                val nanos = if (playTimeNanos <= 0L) FIRST_FRAME_NANOS else playTimeNanos
                val left = rowGlideLeft(distance(initialValue, targetValue), step, durationMs, nanos / 1_000_000f)
                return converter.convertToVector(converter.convertFromVector(targetValue) + left)
            }

            // The way on follows from the distance alone.
            override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
                converter.convertToVector(0f)

            override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long {
                val left = abs(distance(initialValue, targetValue))
                val before = if (left > step) durationMs / 2f * ln(left / step) else 0f
                return ((before + durationMs * sqrt(minOf(left, step) / step)) * 1_000_000f).toLong()
            }
        }

    override fun equals(other: Any?) = other is RowGlideSpec && other.step == step && other.durationMs == durationMs
    override fun hashCode() = 31 * step.hashCode() + durationMs
}
