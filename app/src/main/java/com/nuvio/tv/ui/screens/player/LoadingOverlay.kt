package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R

/** The logo's place, in the middle of the screen, and how far under the middle the line lies. */
private val LOGO_WIDTH = 320.dp
private val LOGO_HEIGHT = 120.dp
private val LINE_DOWN = 92.dp
private val LINE_WIDTH = 160.dp
private val LINE_HEIGHT = 3.dp

/**
 * What stands between Play and the picture: black, the title's logo and a line that fills. One wait can pass through
 * several pages, each with its own cover; [LoadingWait] keeps the line going across them. Words come only when the wait
 * grows long.
 */
@Composable
fun LoadingOverlay(
    visible: Boolean,
    logoUrl: String?,
    title: String? = null,
    message: String? = null,
    sourceLine: String? = null,
    filename: String? = null,
    progress: Float? = null,
    readBytes: (() -> Long)? = null,
    modifier: Modifier = Modifier
) {
    var logoLoadFailed by remember(logoUrl) { mutableStateOf(false) }
    val showLogo = !logoUrl.isNullOrBlank() && !logoLoadFailed && !com.nuvio.tv.ui.components.titlesAsText()

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(250)),
        exit = fadeOut(animationSpec = tween(200)),
        modifier = modifier
    ) {
        val context = LocalContext.current
        val speed = loadingSpeedText(readBytes)
        val fill = remember { mutableFloatStateOf(LoadingWait.fill(SystemClock.elapsedRealtime())) }
        var long by remember { mutableStateOf(LoadingWait.isLong(SystemClock.elapsedRealtime())) }
        val real by rememberUpdatedState(progress)
        val going by rememberUpdatedState(visible)
        LaunchedEffect(Unit) {
            while (true) {
                withFrameNanos { }
                val now = SystemClock.elapsedRealtime()
                // The picture is there: the line runs to its end while the cover fades.
                val target = if (going) maxOf(LoadingWait.fill(now), real ?: 0f) else 1f
                fill.floatValue = maxOf(fill.floatValue, fill.floatValue + (target - fill.floatValue) * LINE_STEP)
                if (going && LoadingWait.isLong(now) != long) long = !long
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (showLogo) {
                    AsyncImage(
                        // No fade of its own: the next page's cover shows the same logo and must not blink.
                        model = remember(context, logoUrl) { ImageRequest.Builder(context).data(logoUrl).build() },
                        contentDescription = stringResource(R.string.cd_loading_logo),
                        onError = { logoLoadFailed = true },
                        modifier = Modifier.width(LOGO_WIDTH).height(LOGO_HEIGHT),
                        contentScale = ContentScale.Fit
                    )
                } else if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = com.nuvio.tv.ui.components.titleStyle(MaterialTheme.typography.headlineMedium),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xl)
                    )
                }

                Box(
                    modifier = Modifier
                        .offset(y = LINE_DOWN)
                        .width(LINE_WIDTH)
                        .height(LINE_HEIGHT)
                        .clip(RoundedCornerShape(NuvioTheme.radii.xxs))
                        .drawBehind {
                            drawRect(Color.White.copy(alpha = 0.22f))
                            drawRect(Color.White, size = size.copy(width = size.width * fill.floatValue))
                        }
                )

                // At the bottom, apart from the logo, so that the logo never moves when the words come.
                if (long && (!sourceLine.isNullOrBlank() || !filename.isNullOrBlank() || !message.isNullOrBlank())) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xxl)
                    ) {
                        val sourceShadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                            blurRadius = 6f
                        )
                        if (!sourceLine.isNullOrBlank()) {
                            Text(
                                text = sourceLine,
                                style = MaterialTheme.typography.labelMedium.copy(shadow = sourceShadow),
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!filename.isNullOrBlank()) {
                            Text(
                                text = filename,
                                style = MaterialTheme.typography.labelMedium.copy(shadow = sourceShadow),
                                color = Color.White.copy(alpha = 0.62f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp)
                            )
                        }
                        if (!sourceLine.isNullOrBlank() || !filename.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Crossfade(
                            targetState = message?.takeIf { it.isNotBlank() },
                            animationSpec = tween(durationMillis = 260),
                            label = "loadingMessageCrossfade",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                        ) { loadingMessage ->
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                if (loadingMessage != null) {
                                    Text(
                                        text = listOfNotNull(loadingMessage, speed).joinToString(" \u00b7 "),
                                        style = MaterialTheme.typography.labelMedium.copy(shadow = sourceShadow),
                                        color = Color.White.copy(alpha = 0.72f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The part of what is left that the line moves in one frame. */
private const val LINE_STEP = 0.2f
