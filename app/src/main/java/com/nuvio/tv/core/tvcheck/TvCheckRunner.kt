package com.nuvio.tv.core.tvcheck

import com.nuvio.tv.core.formatcheck.FormatCheckEnd
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TvCheckStep { NOT_STARTED, FORMATS, SPEED, TUNING, READY }

/** Something the page has to say in plain words. */
enum class TvCheckNote { STOPPED, FORMATS_FAILED, NO_INTERNET, NOTHING_PLAYED, TUNING_FAILED }

internal data class TvCheckState(
    val step: TvCheckStep = TvCheckStep.NOT_STARTED,
    val notes: Set<TvCheckNote> = emptySet(),
    val suggestions: List<TvSuggestion> = emptyList()
)

/** The tests themselves; the runner only knows their order and what each ending means. */
internal interface TvCheckParts {
    suspend fun formats(): FormatCheckEnd

    /** True when a speed was measured and kept. */
    suspend fun speed(): Boolean

    suspend fun hasLastPlayed(): Boolean

    /** Null when it could not finish, or when nothing needs changing. */
    suspend fun tune(): TunePlan?

    suspend fun suggestions(tune: TunePlan?): List<TvSuggestion>
}

/** Formats, then speed, then playback settings against the last title played, then the suggestions. */
internal class TvCheckRunner(private val parts: TvCheckParts) {
    private val _state = MutableStateFlow(TvCheckState())
    val state: StateFlow<TvCheckState> = _state.asStateFlow()

    suspend fun run() {
        val notes = linkedSetOf<TvCheckNote>()
        _state.value = TvCheckState(TvCheckStep.FORMATS)
        when (parts.formats()) {
            FormatCheckEnd.STOPPED -> {
                _state.value = TvCheckState(notes = setOf(TvCheckNote.STOPPED))
                return
            }
            FormatCheckEnd.FAILED -> notes += TvCheckNote.FORMATS_FAILED
            FormatCheckEnd.DONE -> Unit
        }
        _state.value = TvCheckState(TvCheckStep.SPEED, notes.toSet())
        val online = parts.speed()
        if (!online) notes += TvCheckNote.NO_INTERNET
        var tune: TunePlan? = null
        if (!parts.hasLastPlayed()) {
            notes += TvCheckNote.NOTHING_PLAYED
        } else if (online) {
            _state.value = TvCheckState(TvCheckStep.TUNING, notes.toSet())
            try {
                tune = parts.tune()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notes += TvCheckNote.TUNING_FAILED
            }
        }
        _state.value = TvCheckState(TvCheckStep.READY, notes.toSet(), parts.suggestions(tune))
    }

    /** Leaving half way: back to the start, with nothing changed. */
    fun stopped() {
        _state.value = TvCheckState(notes = setOf(TvCheckNote.STOPPED))
    }
}
