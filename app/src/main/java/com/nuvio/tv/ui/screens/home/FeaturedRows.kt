package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Rows with one wide frame. The frame stands still at the left of the chosen row and shows the selected title; the
 * posters slide past underneath it. Everything that opens up around the frame follows from how far the lists have
 * scrolled and is done while placing and drawing, so no card changes size and nothing is measured again on the way.
 */

/** Width of a poster against the poster width setting: larger than in plain rows, since the frame is the page's picture. */
internal const val FEATURED_POSTER_SCALE = 1.4f

/** The rows start right under the menu, and the chosen row's title is their first line. */
internal val FEATURED_ROWS_TOP = 66.dp

/** Room under the frame for the title's details. */
internal val FEATURED_DETAILS_HEIGHT = 80.dp

/** Between a row's title and its posters. */
internal val FEATURED_TITLE_BOTTOM = 14.dp

private const val FEATURED_FRAME_MAX_FRACTION = 0.48f

/** The frame takes the posters' height, held back so its details and the top of the next row always fit. */
internal fun featuredPosterHeight(wanted: Dp, screenHeight: Dp): Dp = minOf(wanted, screenHeight * FEATURED_FRAME_MAX_FRACTION)

/** How open row [row] stands when the rows are scrolled to [position]: 1 for the chosen row, 0 for the others. */
internal fun featuredOpenness(row: Int, position: Float): Float = (1f - abs(row - position)).coerceIn(0f, 1f)

/** How far row [row] is moved down for the chosen row's details. */
internal fun featuredRowShift(row: Int, position: Float, detailsPx: Float): Float =
    detailsPx * (row - position).coerceIn(0f, 1f)

/**
 * How far card [index] is moved aside for the frame when its row is scrolled to [position]. [extraOf] is how much wider
 * the frame is than the card at an index. The card that comes next slides in under the frame's right end; once it is
 * the chosen one, unseen, it stands at the frame's start and leaves from there.
 */
internal fun featuredCardShift(index: Int, position: Float, extraOf: (Int) -> Float, open: Float): Float {
    if (open <= 0f || index <= position) return 0f
    val leaving = position.toInt()
    val arrived = position - leaving
    return (extraOf(leaving) * (1f - arrived) + extraOf(leaving + 1) * arrived) * open
}

/**
 * The card that has come to stand under the frame is not drawn. While it slides it is: part of it shows beside the
 * frame. It comes back as its row is left.
 */
internal fun featuredCardAlpha(index: Int, position: Float, open: Float): Float =
    if (abs(index - position) < 0.02f) 1f - open else 1f

/** A card or row's place in its list, and how far drawing moves it from there. */
internal class FeaturedPlace(val offset: Float, val shift: Float)

/** The list sees a moved card where it is drawn; the scroll that brings it to the start goes by its place in the list. */
internal fun featuredScrollDistance(seenAt: Float, places: List<FeaturedPlace>): Float {
    val place = places.minByOrNull { abs(it.offset + it.shift - seenAt) } ?: return seenAt
    return if (abs(place.offset) < 1f) 0f else place.offset
}

/** How far a list has scrolled, counted in items. */
internal fun LazyListState.featuredPosition(): Float {
    val index = firstVisibleItemIndex
    val offset = firstVisibleItemScrollOffset
    if (offset == 0) return index.toFloat()
    val info = layoutInfo
    val size = info.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: return index.toFloat()
    return index + (offset / (size + info.mainAxisItemSpacing).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
}

@Stable
internal class FeaturedRows(
    val rows: LazyListState,
    val frameWidth: Dp,
    val frameHeight: Dp,
    /** Height of a row's title line, the same in every row so that the frame meets the posters exactly. */
    val titleHeight: Dp,
    private val frameWidthPx: Float,
    val detailsPx: Float
) {
    /**
     * Read straight from the list, never through a derived state: while Compose works out one derived state it drops
     * changes reaching another, and a row that misses its last change stays standing in the wrong place.
     */
    val rowPosition: Float get() = rows.featuredPosition()

    /**
     * The rows that are open or on their way: one at rest, two during a step. A card asks this first, so that during a
     * step only these rows' cards are worked out for each picture, not every card on the screen.
     */
    var openRows: IntRange by mutableStateOf(Snapshot.withoutReadObservation { rowsOpenNow() })
        private set

    private fun rowsOpenNow(): IntRange = rowPosition.let { floor(it).toInt()..ceil(it).toInt() }

    fun noteOpenRows(now: IntRange = rowsOpenNow()) { openRows = now }

    suspend fun followOpenRows() = snapshotFlow { rowsOpenNow() }.collect { noteOpenRows(it) }

    fun openness(row: Int): Float = if (row in openRows) featuredOpenness(row, rowPosition) else 0f

    fun rowShift(row: Int): Float = featuredRowShift(row, rowPosition, detailsPx)

    fun extra(cards: LazyListState, index: Int): Float {
        val size = cards.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: return 0f
        return (frameWidthPx - size).coerceAtLeast(0f)
    }

    /** Scrolls a row so that the focused card comes to stand under the frame. */
    fun cardSpec(row: Int, cards: LazyListState, startPx: Float, rtl: Boolean, animation: BringIntoViewSpec): BringIntoViewSpec =
        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        object : BringIntoViewSpec {
            override val scrollAnimationSpec = animation.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val seenAt = if (rtl) containerSize - startPx - offset - size else offset - startPx
                val position = cards.featuredPosition()
                val open = featuredOpenness(row, rowPosition)
                val distance = featuredScrollDistance(seenAt, cards.layoutInfo.visibleItemsInfo.map {
                    FeaturedPlace(it.offset.toFloat(), featuredCardShift(it.index, position, { i -> extra(cards, i) }, open))
                })
                return if (rtl) -distance else distance
            }
        }

    /** How far the rows scroll until the row whose card is seen at [cardAt] stands at the top. */
    fun rowScrollDistance(cardAt: Float, headerPx: Float): Float =
        featuredScrollDistance(cardAt - headerPx, rows.layoutInfo.visibleItemsInfo.map {
            FeaturedPlace(it.offset.toFloat(), rowShift(it.index))
        })
}

internal val LocalFeaturedRows = staticCompositionLocalOf<FeaturedRows?> { null }

/** Moves a row down for the details of the row above it. */
internal fun Modifier.featuredRow(featured: FeaturedRows?, row: Int): Modifier =
    if (featured == null) this else movedInPlace({ IntOffset(0, featured.rowShift(row).roundToInt()) }) {}

/**
 * Moves something by placing it elsewhere instead of by drawing it elsewhere. It looks the same, but for anything whose
 * layer is moved Compose works out the place of every single part inside again for each picture (RectManager's way for
 * transformed layers); for a new place it moves them all at once. What only [layer] reads is not laid out again.
 */
private fun Modifier.movedInPlace(by: () -> IntOffset, layer: GraphicsLayerScope.() -> Unit): Modifier =
    layout { measurable, constraints ->
        val content = measurable.measure(constraints)
        layout(content.width, content.height) { content.placeWithLayer(by(), layerBlock = layer) }
    }

/** The places of a row's cards. */
@Stable
internal class FeaturedCards(private val featured: FeaturedRows, private val row: Int, private val cards: LazyListState) {
    // Plain reads, for the reason given at FeaturedRows.rowPosition.
    private val open: Float get() = featured.openness(row)

    fun shift(index: Int, open: Float = this.open): Float =
        if (open <= 0f) 0f else featuredCardShift(index, cards.featuredPosition(), { featured.extra(cards, it) }, open)

    fun alpha(index: Int, open: Float = this.open): Float =
        if (open <= 0f) 1f else featuredCardAlpha(index, cards.featuredPosition(), open)

    fun modifier(index: Int, rtl: Boolean): Modifier = Modifier.movedInPlace({
        val shift = shift(index).roundToInt()
        IntOffset(if (rtl) -shift else shift, 0)
    }) {
        alpha = alpha(index)
        // The poster and what little lies on it fade by themselves, or every step to another row takes two surfaces.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

@Composable
internal fun rememberFeaturedCards(row: Int, cards: LazyListState): FeaturedCards? {
    val featured = LocalFeaturedRows.current ?: return null
    return remember(featured, row, cards) { FeaturedCards(featured, row, cards) }
}
