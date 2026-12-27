package com.nuvio.tv.ui.util

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * See-through part by part. `Modifier.alpha` draws everything into a surface of its own first, for as long as it stands
 * there, which is memory the small Fire TV Stick does not have.
 */
fun Modifier.seeThrough(alpha: Float): Modifier = if (alpha >= 1f) this else graphicsLayer {
    this.alpha = alpha
    compositingStrategy = CompositingStrategy.ModulateAlpha
}
