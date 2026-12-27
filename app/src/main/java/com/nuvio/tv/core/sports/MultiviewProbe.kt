package com.nuvio.tv.core.sports

import android.media.MediaCodecList
import android.media.MediaFormat

enum class MultiviewSupport { TWO, SWITCH_ONLY }

/** What a box did with two videos at once: pictures [shown] and [dropped] by both together. */
data class MultiviewReading(val decoders: Int, val refused: Boolean, val shown: Int, val dropped: Int, val memoryLow: Boolean)

/** Two games play side by side only where all of it held; elsewhere one plays and the other is a press away. */
fun multiviewSupport(reading: MultiviewReading): MultiviewSupport {
    val smooth = reading.shown > 0 && reading.dropped * 100L < (reading.shown + reading.dropped).toLong()
    return if (reading.decoders >= 2 && !reading.refused && smooth && !reading.memoryLow) MultiviewSupport.TWO else MultiviewSupport.SWITCH_ONLY
}

/** How many videos of [mime] the box says it decodes at once in hardware. A promise only: playing them is the test. */
fun hardwareDecoders(mime: String = MediaFormat.MIMETYPE_VIDEO_AVC): Int = runCatching {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { !it.isEncoder && !it.name.startsWith("OMX.google.") && !it.name.startsWith("c2.android.") && !it.name.endsWith(".secure") }
        .filter { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
        .maxOfOrNull { it.getCapabilitiesForType(mime).maxSupportedInstances } ?: 0
}.getOrDefault(0)
