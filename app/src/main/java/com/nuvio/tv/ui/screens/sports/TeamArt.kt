package com.nuvio.tv.ui.screens.sports

import android.content.Context
import android.util.LruCache
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.get
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import com.nuvio.tv.ui.v2.appearance.sampleArtworkAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE = 48
private const val DARK_ENOUGH = .11f
internal val NO_TEAM_COLOUR = Color(0xFF2A2F3A)

/** The schedule names no team colours, so a team's comes out of its badge; dark enough for white words on it. */
internal fun teamColour(pixels: IntArray): Color {
    var colour = sampleArtworkAccent(pixels, brightAtLeast = .015f) ?: return NO_TEAM_COLOUR
    while (colour.luminance() > DARK_ENOUGH) colour = lerp(colour, Color.Black, .08f)
    return colour
}

private val known = LruCache<String, Color>(256)

private suspend fun read(context: Context, logo: String): Color? = withContext(Dispatchers.IO) {
    val image = try {
        (context.imageLoader.execute(ImageRequest.Builder(context).data(logo).size(SAMPLE, SAMPLE).allowHardware(false).build()) as? SuccessResult)?.image
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    val bitmap = (image as? BitmapImage)?.bitmap ?: return@withContext null
    val width = minOf(SAMPLE, bitmap.width)
    val height = minOf(SAMPLE, bitmap.height)
    teamColour(IntArray(width * height) { bitmap[(it % width) * bitmap.width / width, (it / width) * bitmap.height / height] })
}

@Composable
internal fun rememberTeamColour(logo: String?): Color {
    if (logo == null) return NO_TEAM_COLOUR
    val context = LocalContext.current
    val colour by produceState(known.get(logo) ?: NO_TEAM_COLOUR, logo) {
        value = known.get(logo) ?: read(context, logo)?.also { known.put(logo, it) } ?: NO_TEAM_COLOUR
    }
    return colour
}

@Composable
internal fun TeamLogo(logo: String?, size: Dp, modifier: Modifier = Modifier) {
    if (logo == null) return
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val request = remember(logo, pixels) { ImageRequest.Builder(context).data(logo).size(pixels, pixels).crossfade(false).build() }
    AsyncImage(request, null, modifier.size(size), contentScale = ContentScale.Fit)
}
