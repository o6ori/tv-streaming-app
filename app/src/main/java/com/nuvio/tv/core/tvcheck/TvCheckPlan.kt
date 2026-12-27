package com.nuvio.tv.core.tvcheck

import com.nuvio.tv.core.assessment.AssessmentApplyPlan
import com.nuvio.tv.core.assessment.AssessmentInputs
import com.nuvio.tv.core.assessment.AssessmentResult
import com.nuvio.tv.core.assessment.IntentProfileOption
import com.nuvio.tv.core.formatcheck.AudioRoute
import com.nuvio.tv.core.formatcheck.FormatCheckSuggestions
import com.nuvio.tv.core.formatcheck.FormatFamily
import com.nuvio.tv.core.formatcheck.FormatSuggestion
import com.nuvio.tv.core.formatcheck.SavedFormatCheck
import com.nuvio.tv.core.streamrules.ViewingStyle

/** The playback settings the tuning step would change, with what it needs to check they still apply. */
internal data class TunePlan(
    val settings: AssessmentApplyPlan,
    val profile: IntentProfileOption?,
    val safeLimitMb: Int,
    val profileId: Int,
    val inputs: AssessmentInputs,
    /** The names of the settings, for the page. */
    val names: List<String>
) {
    companion object {
        /** Null when the box already has the settings that suit it. */
        fun from(result: AssessmentResult, profileId: Int, inputs: AssessmentInputs): TunePlan? {
            if (result.applyPlan.touchedCount == 0) return null
            return TunePlan(
                settings = result.applyPlan,
                profile = null,
                safeLimitMb = result.header.safeLimitMb,
                profileId = profileId,
                inputs = inputs,
                names = result.items.filter { it.changeNeeded && it.key != "engine" }.map { it.title }.distinct()
            )
        }
    }
}

/** One thing Check this TV suggests. Each can be left out before Apply. */
internal sealed interface TvSuggestion {
    data class Style(val style: ViewingStyle) : TvSuggestion

    /** Mark sources in a format that failed on this TV. */
    data class MarkFormat(val family: FormatFamily) : TvSuggestion

    /** Decode this sound in the app: the connection it was tested on could not take it. */
    data class DecodeSound(val route: AudioRoute, val routeKey: String) : TvSuggestion

    data class Tune(val plan: TunePlan) : TvSuggestion
}

internal object TvSuggestions {
    fun from(
        suggestedStyle: ViewingStyle?,
        currentStyle: ViewingStyle?,
        formats: SavedFormatCheck?,
        currentRouteKey: String?,
        tune: TunePlan?
    ): List<TvSuggestion> = buildList {
        if (suggestedStyle != null && suggestedStyle != currentStyle) add(TvSuggestion.Style(suggestedStyle))
        FormatCheckSuggestions.from(formats?.results.orEmpty()).forEach { found ->
            when (found) {
                is FormatSuggestion.Streams -> add(TvSuggestion.MarkFormat(found.family))
                // What the sound system took only holds for the connection it was tested on.
                is FormatSuggestion.AudioDecode ->
                    if (currentRouteKey != null && currentRouteKey == formats?.audioRouteKey) {
                        add(TvSuggestion.DecodeSound(found.route, currentRouteKey))
                    }
            }
        }
        if (tune != null) add(TvSuggestion.Tune(tune))
    }
}
