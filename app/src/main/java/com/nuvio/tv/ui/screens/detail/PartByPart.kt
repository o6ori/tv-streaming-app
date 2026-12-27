package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos

/** More than fit on a screen side by side: once these are there, the row is whole. */
private const val PARTS_IN_SIGHT = 10

/**
 * How many cards of a row may be built by now: one at first, and one more with each picture. A whole row of cast in one
 * picture holds a small stick up for a quarter of a second. A row that scrolls back into the page, or that is to take the
 * remote [atOnce], is whole from the start.
 */
@Composable
internal fun rememberPartsDue(atOnce: Boolean): State<Int> {
    val due = rememberSaveable { mutableIntStateOf(if (atOnce) Int.MAX_VALUE else 1) }
    LaunchedEffect(atOnce) {
        while (!atOnce && due.intValue < PARTS_IN_SIGHT) {
            withFrameNanos { }
            due.intValue++
        }
        due.intValue = Int.MAX_VALUE
    }
    return due
}
