package com.nuvio.tv.core.util

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale

/**
 * Formats a duration as a compact label in the user's language, using the platform's ICU data:
 * "1h 20m" in English, "1 שע׳ 20 דק׳" in Hebrew, "1 ч 20 мин" in Russian, and so on.
 *
 * Returns null for a zero or negative duration so callers can drop the label instead of showing "0m".
 * Single implementation for every place that shows a runtime (hero, home carousel, episode cards,
 * post-play), which previously each hardcoded Latin "h" / "m" units.
 */
fun formatRuntimeMinutes(totalMinutes: Int, locale: Locale = Locale.getDefault()): String? {
    if (totalMinutes <= 0) return null
    // Android builds the whole format again for every call, and Home asks for each title of each row.
    val known = labels[locale] ?: java.util.concurrent.ConcurrentHashMap<Int, String>().also { labels[locale] = it }
    return known[totalMinutes] ?: format(totalMinutes, locale).also { if (known.size < MOST_LABELS) known[totalMinutes] = it }
}

private val labels = java.util.concurrent.ConcurrentHashMap<Locale, java.util.concurrent.ConcurrentHashMap<Int, String>>()
private const val MOST_LABELS = 1_000

/** Reading a language's rules takes about 10 ms on a small stick, so the last one is kept. Safe on several threads. */
@Volatile private var format: Pair<Locale, MeasureFormat?>? = null

private fun formatFor(locale: Locale): MeasureFormat? =
    format?.takeIf { it.first == locale }?.second
        ?: MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.NARROW).also { format = locale to it }

private fun format(totalMinutes: Int, locale: Locale): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val parts = buildList {
        if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
        if (minutes > 0) add(Measure(minutes, MeasureUnit.MINUTE))
    }
    return formatFor(locale)
        ?.formatMeasures(*parts.toTypedArray())
        ?: listOfNotNull(hours.takeIf { it > 0 }?.let { "${it}h" }, minutes.takeIf { it > 0 }?.let { "${it}m" }).joinToString(" ")
}
