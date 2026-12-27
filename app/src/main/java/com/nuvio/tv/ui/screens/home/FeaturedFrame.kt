package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.imageLoader
import coil3.request.SuccessResult
import com.nuvio.tv.R
import com.nuvio.tv.core.image.homePosterCacheKey
import com.nuvio.tv.core.player.LocalTrailerPlayerPool
import com.nuvio.tv.core.player.TrailerVideoPlane
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.LocalNoirPosters
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.components.TrailerPlayer
import com.nuvio.tv.ui.components.noirHeroFilter
import com.nuvio.tv.ui.components.titlesAsText
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.v2.appearance.rememberProgressFill
import com.nuvio.tv.ui.v2.components.nuvioV2Focus
import com.nuvio.tv.ui.v2.components.arcSurfaceColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the frame shows: a title of the chosen row, or the card at the row's end that opens the whole list. */
internal sealed interface FeaturedPick {
    data class Title(val item: ModernCarouselItem) : FeaturedPick
    data class SeeAll(val rowTitle: String) : FeaturedPick
}

internal fun featuredPick(row: HeroCarouselRow?, index: Int): FeaturedPick? {
    val items = row?.items?.list ?: return null
    if (index >= items.size && row.seeAll) return FeaturedPick.SeeAll(row.title)
    return items.getOrNull(index.coerceIn(0, (items.size - 1).coerceAtLeast(0)))?.let { FeaturedPick.Title(it) }
}

internal val ModernCarouselItem.isWaiting: Boolean
    get() = (payload as? ModernPayload.Catalog)?.itemId?.startsWith("__placeholder_") == true

/** A title's wide pictures as its row brought them, best first; the title's looked-up details can come later. */
internal fun ModernCarouselItem.wideArtwork(): HeroArtworkSelection = landscapeHeroArtwork(
    owner = heroOwnerKey(),
    poster = metaPreview?.poster ?: heroPreview.poster,
    background = metaPreview?.background ?: heroPreview.backdrop,
    landscape = metaPreview?.landscapePoster,
    fallbackBackground = heroPreview.backdrop,
    fallbackPoster = heroPreview.poster,
    widePoster = metaPreview?.takeIf { it.posterShape == PosterShape.LANDSCAPE }?.poster
        ?: heroPreview.backdrop?.takeIf { payload is ModernPayload.CollectionFolder }
)

private const val FRAME_LOAD_DELAY_MS = 60L
private const val FRAME_STAND_IN_MS = 120L
private const val FRAME_KEEP_MS = 300L
private const val FRAME_CROSSFADE_MS = 120
private const val FRAME_DETAILS_LEAVE_MS = 60
private const val FRAME_LOGO_WAIT_MS = 500L
private const val FRAME_TRAILER_FADE_MS = 480
private const val TRAILER_CLOSE_MS = 600L
private const val TRAILER_CLOSE_MAX_MS = 3_000L

/**
 * The wide frame of [FeaturedRows]. It answers a press at once: a picture that is ready shows in the same frame, one
 * that is not is stood in for by the poster until it is.
 */
@Composable
internal fun FeaturedFrame(
    pick: State<FeaturedPick?>,
    scene: State<ModernHeroSceneState>,
    deck: FrameDeck,
    neighbours: State<List<ModernCarouselItem>>,
    details: State<(ModernCarouselItem) -> FrameDetails>,
    focused: State<Boolean>,
    width: Dp,
    height: Dp,
    posterWidth: Dp,
    cornerRadius: Dp,
    onTrailerEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }
    val heightPx = with(density) { height.roundToPx() }
    val posterPx = with(density) { posterWidth.roundToPx() }
    SideEffect { HeroImageRequests.width = widthPx; HeroImageRequests.height = heightPx }
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val trailer = rememberFrameTrailer(scene)
    val trailerAlpha = animateFloatAsState(
        targetValue = if (trailer.showing.value) 1f else 0f,
        animationSpec = tween(FRAME_TRAILER_FADE_MS),
        label = "frameTrailer"
    )
    Box(modifier.size(width, height).clearAndSetSemantics { }) {
        Box(Modifier.fillMaxSize().clip(shape)) {
            FrameTrailer(trailer, scene, trailerAlpha, onTrailerEnded, onFirstFrameRendered)
            FramePictures(pick, scene, neighbours, widthPx, heightPx, posterPx, Modifier.fillMaxSize().graphicsLayer {
                alpha = 1f - trailerAlpha.value
            })
            FrameWords(pick, deck, details, width, height)
        }
        FrameEdge(focused, shape)
    }
}

/** The frame and, under it, the selected title's details. */
@Composable
internal fun FeaturedTitle(
    pick: State<FeaturedPick?>,
    scene: State<ModernHeroSceneState>,
    neighbours: State<List<ModernCarouselItem>>,
    details: (ModernCarouselItem) -> FrameDetails,
    rowsMoving: () -> Boolean,
    focused: State<Boolean>,
    featured: FeaturedRows,
    posterWidth: Dp,
    cornerRadius: Dp,
    showImdbRatings: Boolean,
    mdbListShowOnHero: Boolean,
    mdbListRatingOrder: List<String>,
    onTrailerEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit,
    modifier: Modifier = Modifier
) {
    com.nuvio.tv.ui.v2.appearance.HoldArtworkAccent()
    val deck = rememberFrameDeck(pick, neighbours, rowsMoving)
    val latestDetails = rememberUpdatedState(details)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        FeaturedFrame(
            pick, scene, deck, neighbours, latestDetails, focused, featured.frameWidth, featured.frameHeight, posterWidth, cornerRadius,
            onTrailerEnded, onFirstFrameRendered
        )
        Box(Modifier.width(featured.frameWidth * 1.12f)) {
            for (page in deck.pages) if (page.whole) key(page.owner) {
                HeroTitleBlock(
                    previewProvider = { latestDetails.value(page.item).preview },
                    portraitMode = false,
                    descriptionMaxLines = 2,
                    showImdbRatings = showImdbRatings,
                    mdbListShowOnHero = mdbListShowOnHero,
                    mdbListRatingOrder = mdbListRatingOrder,
                    titleShown = false,
                    modifier = Modifier.heightIn(max = FEATURED_DETAILS_HEIGHT).shownOnDeck(pick, page.owner)
                )
            }
        }
    }
}

@Composable
private fun FrameEdge(focused: State<Boolean>, shape: RoundedCornerShape) {
    if (focused.value) Box(Modifier.fillMaxSize().nuvioV2Focus(focused = true, shape = shape, stationary = true))
}

@Composable
private fun FramePictures(
    pick: State<FeaturedPick?>,
    scene: State<ModernHeroSceneState>,
    neighbours: State<List<ModernCarouselItem>>,
    widthPx: Int,
    heightPx: Int,
    posterPx: Int,
    modifier: Modifier
) {
    val context = LocalContext.current
    val loader = context.imageLoader
    val shelf = rememberFrameShelf(pick, neighbours, widthPx, heightPx)
    var current by remember { mutableStateOf<FramePicture?>(null) }
    var outgoing by remember { mutableStateOf<FramePicture?>(null) }
    val fade = remember { Animatable(1f) }
    val item by remember { derivedStateOf { (pick.value as? FeaturedPick.Title)?.item } }
    val owner = item?.heroOwnerKey()
    // The row's own picture stays once shown. Only a title that came without one takes the looked-up picture.
    val urls by remember {
        derivedStateOf {
            val title = item ?: return@derivedStateOf emptyList()
            title.wideArtwork().urls.ifEmpty {
                scene.value.artwork.takeIf { it.ownerKey == title.heroOwnerKey() }?.urls.orEmpty()
            }
        }
    }
    LaunchedEffect(owner, urls, widthPx, heightPx) {
        suspend fun show(picture: FramePicture?) {
            if (picture?.image === current?.image) return
            outgoing = current
            current = picture
            fade.snapTo(0f)
            fade.animateTo(1f, tween(FRAME_CROSSFADE_MS))
            outgoing = null
        }
        // Before the page knows its size there is nothing to ask for: a picture 0 wide is refused.
        if (widthPx <= 0 || heightPx <= 0) {
            android.util.Log.w("FeaturedFrame", "no size yet: ${widthPx}x$heightPx")
            return@LaunchedEffect
        }
        val title = item
        if (title == null || title.isWaiting) {
            show(null)
            return@LaunchedEffect
        }
        urls.firstNotNullOfOrNull { shelf[it] }?.let {
            show(it)
            return@LaunchedEffect
        }
        for (url in urls) {
            val key = HeroImageRequests.backdrop(context, url, widthPx, heightPx).build().memoryCacheKey ?: continue
            val ready = loader.memoryCache?.get(coil3.memory.MemoryCache.Key(key))?.image ?: continue
            show(FramePicture(ready, url, ready.asPainter(context)))
            return@LaunchedEffect
        }
        val poster = title.collapsedArtworkUrl(false)?.let { url ->
            loader.memoryCache?.get(
                coil3.memory.MemoryCache.Key(homePosterCacheKey(url, posterPx, heightPx), title.customPosterCacheExtras(url, false))
            )?.image
        }
        val standIn = launch {
            // Most pictures are there before this; the last one stays up that long, but not under another title's name for long.
            delay(if (poster == null) FRAME_KEEP_MS else FRAME_STAND_IN_MS)
            show(poster?.let { FramePicture(it, null, it.asPainter(context)) })
        }
        // Passed over by a held key: nothing is fetched for a title that is gone again.
        delay(FRAME_LOAD_DELAY_MS)
        for (url in urls) {
            val image = (loader.execute(HeroImageRequests.backdrop(context, url, widthPx, heightPx).build()) as? SuccessResult)?.image
            if (image == null || image.width <= image.height) continue
            standIn.cancel()
            show(FramePicture(image, url, image.asPainter(context)))
            return@LaunchedEffect
        }
    }
    FrameArtworkReport(scene) { current }
    // Drawn straight from the state: a new picture costs neither a rebuild nor a layout.
    val filter = noirHeroFilter()
    Box(modifier.background(arcSurfaceColor(NuvioTheme.colors.BackgroundCard)).drawBehind {
        outgoing?.painter?.let { drawCropped(it, if (current == null) 1f - fade.value else 1f, filter) }
        current?.painter?.let { drawCropped(it, fade.value, filter) }
    })
}

/** The part of [picture] that fills the frame, from its middle; the frame's own clip takes off the rest. */
private fun DrawScope.drawCropped(picture: Painter, alpha: Float, filter: ColorFilter?) {
    val own = picture.intrinsicSize
    if (own.width <= 0f || own.height <= 0f || alpha <= 0f) return
    val scale = maxOf(size.width / own.width, size.height / own.height)
    val drawn = Size(own.width * scale, own.height * scale)
    translate((size.width - drawn.width) / 2f, (size.height - drawn.height) / 2f) {
        with(picture) { draw(drawn, alpha, filter) }
    }
}

/** Tells the title page and the accent colour which picture is on screen once a title has settled. */
@Composable
private fun FrameArtworkReport(scene: State<ModernHeroSceneState>, shown: () -> FramePicture?) {
    val accent = com.nuvio.tv.ui.v2.appearance.LocalArtworkAccent.current
    val pageShown = com.nuvio.tv.ui.navigation.LocalPageShown.current
    val latestShown = rememberUpdatedState(shown)
    LaunchedEffect(accent) {
        snapshotFlow { Triple(scene.value.artwork.ownerKey, latestShown.value()?.url, pageShown.value) }.collect { (owner, url, visible) ->
            if (!visible || owner == null || url == null) return@collect
            val page = HeroBackdropState.selectPageArtwork(owner, url)
            HeroBackdropState.recordDisplayedArtwork(page, url)
            accent?.select(owner, url)
            accent?.imageLoaded(url)
        }
    }
}

@Composable
private fun BoxScope.FrameWords(
    pick: State<FeaturedPick?>,
    deck: FrameDeck,
    details: State<(ModernCarouselItem) -> FrameDetails>,
    width: Dp,
    height: Dp
) {
    val shade = remember {
        Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))
    }
    val shaded = remember { derivedStateOf { (pick.value as? FeaturedPick.Title)?.item?.isWaiting == false } }
    // Neither this nor a title's words are built at a press: they are there already and only drawn or not.
    Box(Modifier.fillMaxSize().drawWithCache { onDrawBehind { if (shaded.value) drawRect(shade) } })
    val seeAll by remember { derivedStateOf { pick.value as? FeaturedPick.SeeAll } }
    seeAll?.let { shown ->
        Column(Modifier.align(Alignment.BottomStart).padding(NuvioTheme.spacing.lg)) {
            Text(
                stringResource(R.string.action_see_all),
                style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary
            )
            Text(shown.rowTitle, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        }
    }
    for (page in deck.pages) key(page.owner) {
        Box(Modifier.fillMaxSize().shownOnDeck(pick, page.owner)) {
            FrameTitle(page, pick, details, width, height)
            page.item.progressFraction?.takeIf { it > 0f }?.let { fraction ->
                val fill = rememberProgressFill()
                Box(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp)
                        .drawBehind { drawRect(fill()) }
                )
            }
        }
    }
}

@Composable
private fun BoxScope.FrameTitle(
    page: FramePage,
    pick: State<FeaturedPick?>,
    details: State<(ModernCarouselItem) -> FrameDetails>,
    width: Dp,
    height: Dp
) {
    val context = LocalContext.current
    val item = page.item
    val rowLogo = item.heroPreview.frozenLogoUrl?.takeIf(String::isNotBlank) ?: item.heroPreview.logo?.takeIf(String::isNotBlank)
    val latestItem = rememberUpdatedState(item)
    val lookedUp by remember {
        derivedStateOf { details.value(latestItem.value).let { it.preview.logo?.takeIf(String::isNotBlank) to it.complete } }
    }
    var failed by remember { mutableStateOf(emptySet<String>()) }
    var drawn by remember { mutableStateOf<String?>(null) }
    val asText = titlesAsText()
    val logo = listOfNotNull(rowLogo, lookedUp.first).firstOrNull { it !in failed }.takeUnless { asText }
    // The name in letters is for a title that has no logo, or one that is long in coming: not for the blink before it.
    var overdue by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { pick.value.ownerKey == page.owner }.collectLatest { shown ->
            if (shown) {
                delay(FRAME_LOGO_WAIT_MS)
                overdue = true
            }
        }
    }
    val place = Modifier.align(Alignment.BottomStart).padding(start = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.md)
    if (logo != null) {
        AsyncImage(
            model = remember(context, logo) { HeroImageRequests.logo(context, logo).build() },
            contentDescription = null,
            onSuccess = { drawn = logo },
            onError = { failed = failed + logo },
            modifier = place.size(width * 0.42f, height * 0.3f),
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart
        )
    }
    if (nameInLetters(logo, drawn, lookedUp.second || asText, overdue)) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.SemiBold, textDirection = item.title.contentTextDirection()
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = place.fillMaxWidth(0.7f)
        )
    }
}

/** Drawn only while its title is the chosen one; it comes up with the title's picture. */
@Composable
private fun Modifier.shownOnDeck(pick: State<FeaturedPick?>, owner: String): Modifier {
    val alpha = remember { Animatable(if (Snapshot.withoutReadObservation { pick.value.ownerKey } == owner) 1f else 0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { pick.value.ownerKey == owner }.collectLatest { shown ->
            alpha.animateTo(if (shown) 1f else 0f, tween(if (shown) FRAME_CROSSFADE_MS else FRAME_DETAILS_LEAVE_MS))
        }
    }
    return graphicsLayer {
        this.alpha = alpha.value
        // Words beside words: each can fade by itself, which takes no drawing surface at every press.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

private data class FrameTrailerLinks(val url: String?, val audioUrl: String?, val playbackKey: String?)

private class FrameTrailerState(
    val shouldPlay: State<Boolean>,
    val showing: State<Boolean>,
    val links: State<FrameTrailerLinks?>
)

@Composable
private fun rememberFrameTrailer(scene: State<ModernHeroSceneState>): FrameTrailerState {
    val shouldPlay = remember { derivedStateOf { scene.value.shouldPlayTrailer } }
    val showing = remember { derivedStateOf { scene.value.shouldPlayTrailer && scene.value.trailerFirstFrameRendered } }
    val last = remember { mutableStateOf<FrameTrailerLinks?>(null) }
    val pool = LocalTrailerPlayerPool.current
    // A trailer that stops stays in place, paused under the returning picture, until its decoder is closed. Taking its
    // picture away while the decoder still draws on it holds up the whole screen.
    LaunchedEffect(pool) {
        snapshotFlow {
            scene.value.takeIf { it.shouldPlayTrailer }
                ?.let { FrameTrailerLinks(it.trailerUrl, it.trailerAudioUrl, it.trailerPlaybackKey) }
        }.collect { live ->
            if (live != null) last.value = live
        }
    }
    LaunchedEffect(shouldPlay.value) {
        if (!shouldPlay.value && last.value != null) {
            delay(TRAILER_CLOSE_MS)
            withTimeoutOrNull(TRAILER_CLOSE_MAX_MS) { pool?.idle?.first { it } }
            last.value = null
        }
    }
    return remember { FrameTrailerState(shouldPlay, showing, last) }
}

/** The trailer lies under the frame's picture, which fades away once the first video frame is there. */
@Composable
private fun FrameTrailer(
    trailer: FrameTrailerState,
    scene: State<ModernHeroSceneState>,
    alpha: State<Float>,
    onEnded: () -> Unit,
    onFirstFrameRendered: () -> Unit
) {
    val links = trailer.links.value ?: return
    // A video plane cannot be filtered, so Noir's trailer stays in the interface, where it is made black and white.
    val noir = LocalNoirPosters.current
    val plane = remember(links, noir) { if (noir) TrailerVideoPlane.TEXTURE else TrailerVideoPlane.current() }
    key(links.playbackKey ?: links.url) {
        Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = if (plane == TrailerVideoPlane.SURFACE) 1f else alpha.value }) {
            TrailerPlayer(
                trailerUrl = links.url,
                trailerAudioUrl = links.audioUrl,
                isPlaying = trailer.shouldPlay.value,
                onEnded = onEnded,
                onFirstFrameRendered = onFirstFrameRendered,
                muted = scene.value.trailerMuted,
                cropToFill = true,
                autoCropLetterbox = true,
                overscanZoom = MODERN_TRAILER_OVERSCAN_ZOOM,
                modifier = Modifier.fillMaxSize(),
                videoPlane = plane
            )
        }
    }
}
