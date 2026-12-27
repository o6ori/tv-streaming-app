package com.nuvio.tv.core.sports

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TwoGamesLayout { SIDE_BY_SIDE, LARGE_AND_SMALL }

data class TwoGamesState(
    /** The box plays one video at a time; the other game is a press away. */
    val oneAtATime: Boolean,
    val layout: TwoGamesLayout = TwoGamesLayout.SIDE_BY_SIDE,
    val heard: Int = 0,
    val large: Int = 0,
    val full: Int? = null,
    val open: Set<Int> = setOf(0, 1),
    /** The box took the second decoder away while both were playing. */
    val lostSecond: Boolean = false
) {
    val done: Boolean get() = open.isEmpty()

    /** Whether game [index] needs a decoder now. */
    fun plays(index: Int): Boolean = index in open && if (oneAtATime) index == heard else full == null || full == index

    /**
     * The tallest picture game [index] asks for, or null for no limit. A 4K Plus stick played two at 720p for ten
     * minutes without losing a picture; beside another one, 1080p stood still after a minute and a half.
     */
    fun maxHeight(index: Int): Int? = when {
        oneAtATime || full != null || open.size < 2 -> null
        layout == TwoGamesLayout.SIDE_BY_SIDE || index == large -> 720
        else -> 480
    }
}

/** Which of two games is seen, heard and large. Holds no player, so that every rule can be tested. */
class TwoGamesController(support: MultiviewSupport) {
    private val _state = MutableStateFlow(TwoGamesState(oneAtATime = support == MultiviewSupport.SWITCH_ONLY))
    val state: StateFlow<TwoGamesState> = _state.asStateFlow()

    fun hear(index: Int) = change { if (index in it.open) it.copy(heard = index) else it }

    fun enlarge(index: Int) = change { if (index !in it.open || it.oneAtATime) it else it.copy(full = index, heard = index) }

    /** The other game: heard, and in the large picture where there is one. */
    fun swap() = change {
        val other = 1 - if (it.oneAtATime) it.heard else it.large
        if (other in it.open) it.copy(heard = other, large = other, full = it.full?.let { other }) else it
    }

    fun setLayout(layout: TwoGamesLayout) = change { if (it.oneAtATime) it else it.copy(layout = layout, large = it.heard) }

    fun close(index: Int) = change {
        val left = it.open - index
        it.copy(open = left, full = null, heard = left.singleOrNull() ?: it.heard, large = left.singleOrNull() ?: it.large)
    }

    fun decoderLost(index: Int) = change {
        if (it.oneAtATime || it.open.size < 2) it else it.copy(oneAtATime = true, lostSecond = true, full = null, heard = 1 - index, large = 1 - index)
    }

    /** False when there is nothing left to go back from. */
    fun back(): Boolean {
        if (_state.value.full == null) return false
        change { it.copy(full = null) }
        return true
    }

    private fun change(how: (TwoGamesState) -> TwoGamesState) = _state.update(how)
}
