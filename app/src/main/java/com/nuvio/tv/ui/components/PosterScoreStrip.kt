package com.nuvio.tv.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.nuvio.tv.R
import com.nuvio.tv.data.mdblist.PosterScore
import com.nuvio.tv.data.mdblist.PosterScoreBook
import com.nuvio.tv.data.mdblist.ScoreSource
import com.nuvio.tv.data.mdblist.posterScores
import com.nuvio.tv.data.mdblist.scoresOnPosters
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.MDBListSettings
import kotlinx.coroutines.flow.Flow

/** What every strip shares: the scores, the little logos and one text measurer, so a poster brings nothing of its own. */
class PosterScoreArt(val book: PosterScoreBook, private val measurer: TextMeasurer) {
    internal var icons by mutableStateOf<Map<ScoreIcon, ImageBitmap>>(emptyMap())
    /** There are only a few hundred different scores, and every row that comes up shows the same ones again. */
    private val laidOut = HashMap<String, TextLayoutResult>()
    internal fun words(text: String): TextLayoutResult = laidOut.getOrPut(text) { measurer.measure(text, ScoreText) }
}

/** Null where posters carry no scores. */
val LocalPosterScores = staticCompositionLocalOf<PosterScoreArt?> { null }

internal enum class ScoreIcon(val res: Int) {
    IMDB(R.raw.imdb_logo_2016),
    FRESH(R.raw.mdblist_tomatoes),
    ROTTEN(R.raw.mdblist_tomatoes_rotten),
    METACRITIC(R.drawable.mdblist_metacritic)
}

private val PosterScore.icon
    get() = when (source) {
        ScoreSource.IMDB -> ScoreIcon.IMDB
        ScoreSource.TOMATOES -> if (low) ScoreIcon.ROTTEN else ScoreIcon.FRESH
        ScoreSource.METACRITIC -> ScoreIcon.METACRITIC
    }

/** `adb shell setprop debug.arc.scores 0` leaves the strips out, for comparing on a box; read once. */
private val stripsOn: Boolean by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.scores") as? String
    }.getOrNull() != "0"
}

@Composable
fun rememberPosterScoreArt(
    settings: Flow<MDBListSettings>,
    remoteRestedMs: () -> Long,
    look: suspend (id: String, type: String) -> MDBListRatings?
): PosterScoreArt? {
    if (!stripsOn) return null
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val art = remember { PosterScoreArt(PosterScoreBook(scope, remoteRestedMs, look = look), measurer) }
    val context = LocalContext.current
    val iconPx = with(LocalDensity.current) { 32.dp.roundToPx() }
    LaunchedEffect(art) {
        settings.collect { now ->
            val sources = now.scoresOnPosters()
            if (sources.isNotEmpty() && art.icons.isEmpty()) art.icons = loadIcons(context, iconPx)
            art.book.choose(sources)
        }
    }
    return art
}

private suspend fun loadIcons(context: Context, px: Int): Map<ScoreIcon, ImageBitmap> =
    ScoreIcon.entries.mapNotNull { icon ->
        val request = ImageRequest.Builder(context).data(icon.res).size(px, px).allowHardware(false).build()
        val image = runCatching { SingletonImageLoader.get(context).execute(request).image }.getOrNull() ?: return@mapNotNull null
        icon to image.toBitmap().asImageBitmap()
    }.toMap()

/**
 * The scores along the bottom of a poster. Only the drawing reads them, so an answer that arrives redraws this strip
 * and measures or rebuilds nothing. On a wide card they keep to the end, out of the title's way.
 */
@Composable
fun PosterScoreStrip(itemId: String?, itemType: String?, modifier: Modifier = Modifier) {
    val art = LocalPosterScores.current ?: return
    // Without a key, or switched off, a poster carries nothing extra at all. That changes once in a long while.
    if (itemId == null || itemType == null || art.book.chosen.value.isEmpty()) return
    val ratings = remember(art, itemId, itemType) { art.book.ratings(itemId, itemType) }
    Spacer(
        modifier.drawWithCache {
            val scores = ratings.value?.let { posterScores(it, art.book.chosen.value) }.orEmpty()
            val icons = art.icons
            if (scores.isEmpty()) return@drawWithCache onDrawBehind { }
            val iconHeight = 10.dp.toPx()
            val between = 3.dp.toPx()
            val pieces = scores.map { score ->
                val icon = icons[score.icon]
                Triple(icon, icon?.let { iconHeight * it.width / it.height } ?: 0f, art.words(score.text))
            }
            val pad = 6.dp.toPx()
            val gap = 7.dp.toPx()
            val room = size.width - 2 * pad
            // Three scores fill a narrow poster: they move closer first, and the last one goes if that is not enough.
            var shown = pieces
            fun wide(space: Float) = shown.sumOf { (_, icon, text) -> (icon + between + text.size.width).toDouble() }.toFloat() + space * (shown.size - 1)
            while (shown.size > 1 && wide(4.dp.toPx()) > room) shown = shown.dropLast(1)
            val space = if (wide(gap) > room) 4.dp.toPx() else gap
            val total = wide(space)
            val left = if (size.width > size.height) size.width - pad - total else (size.width - total) / 2
            val middle = size.height - 11.dp.toPx()
            val shadeTop = size.height - 34.dp.toPx()
            val shade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)), startY = shadeTop, endY = size.height)
            onDrawBehind {
                drawRect(shade, topLeft = Offset(0f, shadeTop))
                var x = left
                shown.forEach { (icon, width, text) ->
                    if (icon != null) drawImage(
                        icon,
                        dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), (middle - iconHeight / 2).toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(width.toInt(), iconHeight.toInt())
                    )
                    x += width + between
                    drawText(text, topLeft = Offset(x, middle - text.size.height / 2f))
                    x += text.size.width + space
                }
            }
        }
    )
}

private val ScoreText = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
