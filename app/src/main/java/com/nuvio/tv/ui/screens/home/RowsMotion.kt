package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull

/** Whether a page's rows are sliding, for what is loaded outside the page. */
@Stable
class RowsMotion {
    var source by mutableStateOf<(() -> Boolean)?>(null)
    val moving: Boolean get() = source?.invoke() == true
}

/** Rests shorter than this are the pauses of someone walking along a row: what can wait, waits for a longer one. */
internal const val ROWS_REST_MS = 200L

/** Returns once the rows have stood still for [restMs] on end. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun untilAtRest(restMs: Long, moving: () -> Boolean) {
    snapshotFlow(moving).transformLatest { sliding ->
        if (!sliding) {
            delay(restMs)
            emit(Unit)
        }
    }.first()
}

/** The longest that news waits for the rows, in case they never seem to stop. */
internal const val ROWS_MOTION_MAX_MS = 1_500L

/**
 * News that comes in while the rows slide waits until they have come to rest: showing it builds cards again, and a slide on a
 * small stick has no time for that. Only the newest is shown then.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.onceStill(moving: () -> Boolean): Flow<T> = transformLatest { news ->
    if (moving()) withTimeoutOrNull(ROWS_MOTION_MAX_MS) { untilAtRest(ROWS_REST_MS, moving) }
    emit(news)
}
