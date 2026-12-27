package com.nuvio.tv.core.tvcheck

import android.content.Context
import com.nuvio.tv.core.assessment.DeviceAssessmentApplier
import com.nuvio.tv.core.formatcheck.FormatCheckStore
import com.nuvio.tv.core.formatcheck.FormatFamily
import com.nuvio.tv.core.formatcheck.StreamAction
import com.nuvio.tv.core.streamrules.TraitKeys
import com.nuvio.tv.core.streamrules.ViewingStyle
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamChoiceSettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** What the settings were before Apply. */
internal data class TvCheckUndo(
    val profileId: Int,
    val style: ViewingStyle?,
    val rules: Map<FormatFamily, StreamAction>,
    /** Sounds the app already decoded because of an earlier check. */
    val audio: List<String>,
    val tuned: Boolean
) {
    fun encode(): String = JSONObject().apply {
        put("profileId", profileId)
        style?.let { put("style", it.name) }
        put("rules", FormatCheckStore.encodeRules(rules))
        put("audio", JSONArray(audio))
        put("tuned", tuned)
    }.toString()

    companion object {
        fun decode(raw: String?): TvCheckUndo? = raw?.let {
            runCatching {
                val json = JSONObject(it)
                val audio = json.getJSONArray("audio")
                TvCheckUndo(
                    profileId = json.getInt("profileId"),
                    style = TraitKeys.enumOrNull<ViewingStyle>(json.optString("style")),
                    rules = FormatCheckStore.decodeRules(json.getString("rules")),
                    audio = (0 until audio.length()).map(audio::getString),
                    tuned = json.getBoolean("tuned")
                )
            }.getOrNull()
        }
    }
}

/** Applies what Check this TV suggests in one go, and puts everything back in one go. */
@Singleton
internal class TvCheckApplier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val streamChoice: StreamChoiceSettingsDataStore,
    private val player: PlayerSettingsDataStore
) {
    private val lock = Mutex()

    /** True while this profile has something to undo. */
    val canUndo: Flow<Boolean> = FormatCheckStore.tvCheckUndo(context).map { raw ->
        TvCheckUndo.decode(raw)?.profileId == player.activeProfileId
    }

    /** False when the settings changed since the check, in which case nothing is written. */
    suspend fun apply(chosen: List<TvSuggestion>): Boolean = lock.withLock {
        // Once it starts it finishes: leaving the page must not leave half of it applied.
        withContext(NonCancellable) {
            val profileId = player.activeProfileId
            val tune = chosen.filterIsInstance<TvSuggestion.Tune>().firstOrNull()?.plan
            val rulesBefore = FormatCheckStore.rules(context).first()
            val audioBefore = FormatCheckStore.appliedAudio(context).first()
            val before = TvCheckUndo(profileId, streamChoice.settings.first().style, rulesBefore, audioBefore, tuned = tune != null)
            val earlierUndo = FormatCheckStore.tvCheckUndo(context).first()
            FormatCheckStore.saveTvCheckUndo(context, before.encode())
            if (tune != null) {
                try {
                    DeviceAssessmentApplier.applyValidated(
                        player, tune.settings, tune.profile, tune.safeLimitMb, tune.profileId, tune.inputs
                    ) { player.activeProfileId == tune.profileId }
                } catch (_: DeviceAssessmentApplier.StaleAssessment) {
                    FormatCheckStore.saveTvCheckUndo(context, earlierUndo)
                    return@withContext false
                }
            }
            chosen.filterIsInstance<TvSuggestion.Style>().firstOrNull()?.let { streamChoice.setStyle(it.style) }
            val sounds = chosen.filterIsInstance<TvSuggestion.DecodeSound>()
            sounds.forEach { player.recordAudioRejection(it.routeKey, it.route.name) }
            val marks = chosen.filterIsInstance<TvSuggestion.MarkFormat>().map { it.family }
            if (sounds.isNotEmpty() || marks.isNotEmpty()) {
                FormatCheckStore.saveRules(
                    context,
                    // A format the person hid stays hidden.
                    marks.associateWith { StreamAction.WARN } + rulesBefore,
                    (audioBefore + sounds.map { "${it.routeKey}::${it.route.name}" }).distinct()
                )
            }
            true
        }
    }

    suspend fun undo(): Boolean = lock.withLock {
        withContext(NonCancellable) {
            val before = TvCheckUndo.decode(FormatCheckStore.tvCheckUndo(context).first()) ?: return@withContext false
            if (before.profileId != player.activeProfileId) return@withContext false
            if (before.tuned) DeviceAssessmentApplier.revert(player, before.profileId)
            streamChoice.setStyle(before.style)
            FormatCheckStore.appliedAudio(context).first().filter { it !in before.audio }.forEach { player.clearAudioRejection(it) }
            FormatCheckStore.saveRules(context, before.rules, before.audio)
            FormatCheckStore.saveTvCheckUndo(context, null)
            true
        }
    }
}
