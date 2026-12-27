package com.nuvio.tv.smoke

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.GameScore
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsLink
import com.nuvio.tv.core.sports.SportsRow
import com.nuvio.tv.core.sports.SportsTeam
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.sports.GameCard
import com.nuvio.tv.ui.screens.sports.GamesRow
import com.nuvio.tv.ui.screens.sports.SportsActions
import com.nuvio.tv.ui.screens.sports.SportsPage
import com.nuvio.tv.ui.screens.sports.SportsUiState
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.player.PauseChoice
import com.nuvio.tv.ui.v2.player.PauseTitle
import com.nuvio.tv.ui.v2.player.V2PauseScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of pages that the walk through the app does not reach. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = android.app.Application::class)
class LooksTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun look(name: String, page: @Composable () -> Unit) {
        compose.setContent { NuvioTheme { page() } }
        repeat(8) { compose.waitForIdle(); Thread.sleep(60) }
        compose.runOnUiThread { compose.activity.window.decorView.savePicture(name) }
    }

    private fun team(id: Int, name: String, colour: Int) = SportsTeam("nba:$id", name, name, null, "https://logo/${colour}.png")

    private fun logos() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(compose.activity).components {
            add(Fetcher.Factory<coil3.Uri> { data, _, _ ->
                object : Fetcher {
                    override suspend fun fetch(): FetchResult {
                        val wide = "wide" in data.toString()
                        val bitmap = Bitmap.createBitmap(if (wide) 640 else 96, if (wide) 360 else 96, Bitmap.Config.ARGB_8888)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = data.toString().substringAfterLast('/').substringBefore('.').toInt() }
                        Canvas(bitmap).run {
                            if (wide) { drawColor(paint.color); paint.color = -1; drawCircle(180f, 170f, 90f, paint); drawCircle(460f, 170f, 90f, paint) } else drawCircle(48f, 48f, 46f, paint)
                        }
                        return ImageFetchResult(bitmap.asImage(), false, DataSource.MEMORY)
                    }
                }
            })
        }.build())
    }

    @Test
    fun sportsLinks() {
        logos()
        val link = SportsLink.Playlist("https://x/list", "My list")
        fun event(at: Int, title: String, picture: String?, startsAt: Long? = null) = SportsEvent("e$at", title, startsAt, picture, "Today", link, "$at", "tv")
        look("look-sports-links") {
            SportsPage(SportsUiState(rows = listOf(
                SportsRow.Live(listOf(event(1, "Everton vs Sunderland", "https://wide/${0xFF1B7A3A.toInt()}.png", System.currentTimeMillis()))),
                SportsRow.Group("Today", listOf(event(2, "Tottenham Hotspur vs Bournemouth", "https://wide/${0xFF7A1B3A.toInt()}.png"),
                    event(3, "A channel with a badge", "https://badge/${0xFFE03A3E.toInt()}.png"), event(4, "A channel without a picture", null)))
            ), links = listOf(link)), "e1", SportsActions())
        }
    }

    @Test
    fun sports() {
        logos()
        val link = SportsLink.Playlist("https://x/list", "My list")
        val now = System.currentTimeMillis()
        fun game(id: String, home: SportsTeam, away: SportsTeam, phase: GamePhase, score: GameScore?, period: Int? = null, competition: String = "nba") =
            ScheduledGame(id, competition, home, away, now + if (phase == GamePhase.COMING) 90_000_000 else -3_600_000, phase, score, null, period)
        val nuggets = team(1, "Nuggets", 0xFF1B3A7A.toInt())
        val blazers = team(2, "Trail Blazers", 0xFFE03A3E.toInt())
        val celtics = team(3, "Celtics", 0xFF007A33.toInt())
        val suns = team(4, "Suns", 0xFFE56020.toInt())
        val channel = SportsEvent("e1", "NBA League Pass 02", null, null, "NBA", link, "1", "tv")
        val news = (1..6).map { SportsEvent("n$it", "Channel number $it", null, null, "News", link, "$it", "tv") }
        look("look-sports") {
            SportsPage(
                SportsUiState(
                    rows = listOf(SportsRow.Group("News", news)), links = listOf(link), hasGamesKey = true,
                    games = listOf(
                        GamesRow(Competitions.NBA, listOf(
                            GameCard(game("a", blazers, nuggets, GamePhase.ON, GameScore(49, 58), 3), channel), GameCard(game("b", celtics, suns, GamePhase.COMING, null), null),
                            GameCard(game("c", suns, nuggets, GamePhase.OVER, GameScore(101, 99)), null)
                        )),
                        GamesRow(Competitions.NFL, listOf(GameCard(game("d", blazers, suns, GamePhase.ON, GameScore(7, 14), 2, "nfl"), null)))
                    )
                ), "featured:a", SportsActions()
            )
        }
    }

    @Test
    fun pause() = look("look-pause") {
        val play = remember { FocusRequester() }
        LaunchedEffect(Unit) { play.requestFocus() }
        Box(Modifier.fillMaxSize().background(Color(0xFF35506B))) {
            V2PauseScreen(
                PauseTitle("Breaking Bad", "S3: E9 \u201CFire Pink\u201D", null), ScoutRating.entries[1], {},
                listOf("English", "English subtitles", "Episodes", "Sources").map { PauseChoice(it, remember { FocusRequester() }) {} },
                play, remember { FocusRequester() }, remember { FocusRequester() }, remember { FocusRequester() }, remember { FocusRequester() }, null, {}, {}, {}, {}, {}, {}, true, Modifier, Modifier,
                { Text("56:10", color = Color.White) }, { Text("06:42", color = Color.White) }
            ) { _, _ -> Box(Modifier.fillMaxWidth().height(4.dp).background(Color.White).align(Alignment.Center)) }
        }
    }

    @Test
    fun readMore() = look("look-readmore") {
        Box(Modifier.fillMaxSize().background(Color(0xFF35506B))) { com.nuvio.tv.ui.components.ReadMorePill(false, Modifier.align(Alignment.Center)) }
    }
}
