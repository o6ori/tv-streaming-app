package com.nuvio.tv.ui.screens.sports

import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.TwoGamesController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What went wrong with a game: its link does not play, or the box has no decoder left for it. */
internal enum class GameTrouble { LINK, DECODER }

/** Pictures shown and left out since a player started. */
internal data class Pictures(val shown: Int, val dropped: Int)

/** One playing game. */
internal interface GamePlayback {
    fun open(link: LiveLink)
    fun limit(maxHeight: Int?)
    fun hear(on: Boolean)
    fun pictures(): Pictures
    fun release()
}

/** Gives each of the two games a player while [controller] wants it to play, and takes it to its next link when one fails. */
internal class TwoGamesPlayers(
    private val requests: List<LiveRequest>,
    private val controller: TwoGamesController,
    private val make: (index: Int, trouble: (GameTrouble) -> Unit) -> GamePlayback
) {
    private val _playing = MutableStateFlow<Map<Int, GamePlayback>>(emptyMap())
    val playing: StateFlow<Map<Int, GamePlayback>> = _playing.asStateFlow()

    /** Games of which no link plays. */
    private val _out = MutableStateFlow<Set<Int>>(emptySet())
    val out: StateFlow<Set<Int>> = _out.asStateFlow()

    private val link = IntArray(requests.size)
    private var shown = true
    private var before: Map<GamePlayback, Pictures> = emptyMap()
    private var stutters = 0

    fun sync() {
        val state = controller.state.value
        fun wanted(index: Int) = shown && index !in _out.value && state.plays(index)
        // First let go, so that a box with a single decoder has it free for the next one.
        _playing.value.keys.filterNot(::wanted).forEach(::letGo)
        requests.indices.filter(::wanted).forEach { index ->
            val player = _playing.value[index] ?: start(index)
            player.limit(state.maxHeight(index))
            player.hear(state.heard == index)
        }
    }

    /** False while the page is out of sight: nothing plays there, and each game comes back at its live moment. */
    fun show(on: Boolean) {
        shown = on
        sync()
    }

    /** Asked every ten seconds: a box that can't keep up with two pictures gets one, instead of two bad ones. */
    fun look() {
        val both = _playing.value.values.takeIf { it.size > 1 }.orEmpty()
        val now = both.associateWith { it.pictures() }
        val bad = now.any { (player, pictures) ->
            // The count starts over when the picture's size changes.
            val last = before[player]?.takeIf { it.shown <= pictures.shown } ?: return@any false
            val dropped = pictures.dropped - last.dropped
            dropped * 10 > pictures.shown - last.shown + dropped
        }
        before = now
        stutters = if (bad) stutters + 1 else 0
        if (stutters < BAD_LOOKS) return
        stutters = 0
        controller.decoderLost(1 - controller.state.value.heard)
        sync()
    }

    fun retry(index: Int) {
        link[index] = 0
        _out.update { it - index }
        sync()
    }

    private fun start(index: Int): GamePlayback {
        lateinit var player: GamePlayback
        player = make(index) { trouble -> if (_playing.value[index] === player) onTrouble(index, player, trouble) }
        _playing.update { it + (index to player) }
        player.open(requests[index].links[link[index]])
        return player
    }

    private fun letGo(index: Int) {
        val player = _playing.value[index] ?: return
        _playing.update { it - index }
        player.release()
    }

    private fun onTrouble(index: Int, player: GamePlayback, trouble: GameTrouble) {
        if (trouble == GameTrouble.DECODER && _playing.value.size > 1) {
            controller.decoderLost(index)
            return sync()
        }
        if (++link[index] < requests[index].links.size) return player.open(requests[index].links[link[index]])
        link[index] = 0
        _out.update { it + index }
        sync()
    }

    private companion object {
        const val BAD_LOOKS = 3
    }
}
