package com.nuvio.tv.core.sports

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.secret.SecretBox
import com.nuvio.tv.core.server.SetupAnswer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SportsScheduleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("America/New_York")
    private var now = Instant.parse("2026-12-26T17:00:00Z").toEpochMilli()
    private val minute = 60_000L
    private val asked = CopyOnWriteArrayList<HttpUrl>()
    private val shownWhenAsked = CopyOnWriteArrayList<Int>()
    private var code = 200
    private var state = "In progress"
    private var totals = mapOf("NCAA/nba" to 180)
    private val server: MockWebServer = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                asked += url
                shownWhenAsked += schedule.state.value.games.size
                if (code != 200) return MockResponse().setResponseCode(code)
                if (request.getHeader("x-rapidapi-key") != "k3y") return MockResponse().setResponseCode(401)
                val path = url.pathSegments
                if (path.last() == "leagues") return MockResponse().setBody(
                    """{"data":[{"id":5,"name":"Premier League","country":{"name":"Egypt"}},{"id":39,"name":"Premier League","country":{"name":"England"}}]}"""
                )
                val offset = url.queryParameter("offset")?.toInt() ?: 0
                val league = url.queryParameter("league")
                val date = url.queryParameter("date")
                return MockResponse().setBody(
                    """{"data":[{"id":"${path[0]}$league$date$offset","date":"${date}T17:00:00.000Z","homeTeam":{"id":1,"name":"A","displayName":"Aa A"},"awayTeam":{"id":2,"name":"B","displayName":"Bb B"},
                    "state":{"description":"${if (date == "2026-12-26") state else "Scheduled"}","score":{"current":"1 - 0"}}}],"pagination":{"totalCount":${totals["$league/${path[0]}"] ?: 1}}}"""
                )
            }
        }
        start()
    }
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val settings = ScoreSettings(context, SecretBox { secret })
    private fun schedule(): SportsSchedule = SportsSchedule(context, Highlightly(OkHttpClient(), settings, context, server.url("/"), { now }), settings, { zone }, { now })
    private val schedule: SportsSchedule by lazy { schedule() }

    @After fun stop() = server.shutdown()

    private fun follow(vararg competitions: Competition) = settings.setCompetitions(competitions.map { it.id })
    private fun key() = runBlocking { settings.saveKey("k3y") }

    @Test
    fun `without a key nothing is asked`() = runBlocking {
        schedule.refresh()
        assertTrue(asked.isEmpty())
        assertEquals(ScheduleProblem.NO_KEY, schedule.state.value.problem)
    }

    @Test
    fun `today and tomorrow of followed leagues in season, in the TV's own days`() = runBlocking {
        key()
        follow(Competitions.NFL, Competitions.MLB)
        schedule.refresh()
        assertEquals(listOf("2026-12-26", "2026-12-27"), asked.map { it.queryParameter("date") })
        assertEquals(setOf("NFL"), asked.map { it.queryParameter("league") }.toSet())
        assertEquals("America/New_York", asked.first().queryParameter("timezone"))
        assertEquals(2, schedule.state.value.games.size)
        now += 5 * 60 * minute
        schedule.refresh()
        assertEquals("still fresh", 2, asked.size)
        now += 2 * 60 * minute
        schedule.refresh()
        assertEquals("today again, tomorrow not", 3, asked.size)
    }

    @Test
    fun `what was read survives a restart`() = runBlocking {
        key()
        follow(Competitions.NFL)
        schedule.refresh()
        val again = schedule()
        again.refresh()
        assertEquals(2, asked.size)
        assertEquals(schedule.state.value.games, again.state.value.games)
    }

    @Test
    fun `days kept by a version that knew no badges are read again`() = runBlocking {
        key(); follow(Competitions.NFL)
        val today = LocalDate.parse("2026-12-26")
        val old = java.io.File(context.cacheDir, "sports_schedule.json")
        old.writeText(listOf(today, today.plusDays(1)).joinToString(",", "[", "]") {
            """{"competition":"${Competitions.NFL.id}","date":"$it","at":$now,"pages":1,"games":[]}"""
        })
        schedule.refresh()
        assertEquals(2, asked.size)
        assertFalse(old.exists())
    }

    @Test
    fun `what has been read shows while the rest is on its way`() = runBlocking {
        key(); follow(Competitions.NFL, Competitions.NBA)
        schedule.refresh()
        assertEquals(listOf(0, 1, 2, 3), shownWhenAsked)
        assertEquals(4, schedule.state.value.games.size)
    }

    @Test
    fun `a full Saturday stays within the day`() = runBlocking {
        key()
        totals = mapOf("NCAA/nba" to 280)
        follow(Competitions.NFL, Competitions.CFB, Competitions.CBB, Competitions.PREMIER_LEAGUE)
        repeat(12 * 60) {
            schedule.refresh()
            schedule.live()
            now += minute
        }
        assertTrue("asked ${asked.size}", asked.size in 40..90)
    }

    @Test
    fun `live scores every five minutes at most, and only while a game is on`() = runBlocking {
        key()
        follow(Competitions.NFL)
        schedule.refresh()
        repeat(10) { schedule.live(); now += minute }
        assertEquals("one more at 5 minutes", 3, asked.size)
        state = "Finished"
        now += 5 * minute
        schedule.live()
        val before = asked.size
        repeat(30) { schedule.live(); now += minute }
        assertEquals(before, asked.size)
    }

    @Test
    fun `followed teams and the league on screen come first`() = runBlocking {
        key()
        follow(Competitions.NFL, Competitions.NBA, Competitions.CFB)
        settings.setFollowed(SportsTeam("nba:1", "Aa A", "A", null), true)
        schedule.refresh(first = Competitions.CFB.id)
        assertEquals(listOf("american-football/NCAA", "nba/NBA", "american-football/NFL"), asked.map { it.pathSegments[0] + "/" + it.queryParameter("league") }.distinct())
    }

    @Test
    fun `a refused key says so and waits, and a new one starts again`() = runBlocking {
        key()
        follow(Competitions.NFL)
        code = 401
        schedule.refresh()
        assertEquals(ScheduleProblem.REFUSED, schedule.state.value.problem)
        assertEquals(1, asked.size)
        schedule.refresh()
        assertEquals(1, asked.size)
        code = 200
        key()
        schedule.refresh()
        assertNull(schedule.state.value.problem)
        assertEquals(3, asked.size)
    }

    @Test
    fun `used up waits for the next day`() = runBlocking {
        key()
        follow(Competitions.NFL)
        code = 429
        schedule.refresh()
        assertEquals(ScheduleProblem.USED_UP, schedule.state.value.problem)
        code = 200
        schedule.refresh()
        assertEquals(1, asked.size)
        now += 24 * 60 * minute
        schedule.refresh()
        assertEquals(3, asked.size)
        assertNull(schedule.state.value.problem)
    }

    @Test
    fun `a soccer league is looked up once, in its own country`() = runBlocking {
        key()
        follow(Competitions.PREMIER_LEAGUE)
        schedule.refresh()
        assertEquals(listOf("leagues", "matches", "matches"), asked.map { it.pathSegments.last() })
        assertEquals("39", asked[1].queryParameter("leagueId"))
        now += 48 * 60 * minute
        schedule.refresh()
        assertEquals(1, asked.count { it.pathSegments.last() == "leagues" })
    }

    @Test
    fun `days follow the zone across a clock change`() {
        // 1 November 2026 has 25 hours in New York.
        assertEquals(LocalDate.of(2026, 11, 1), dayOf(Instant.parse("2026-11-02T04:30:00Z").toEpochMilli(), zone))
        assertEquals(LocalDate.of(2026, 11, 2), dayOf(Instant.parse("2026-11-02T05:30:00Z").toEpochMilli(), zone))
    }

    @Test
    fun `the key is kept sealed and says nothing about itself`() = runBlocking {
        assertEquals(SetupAnswer.WRONG_SHAPE, settings.saveKey("two words"))
        key()
        val kept = context.getSharedPreferences(ScoreSettings.KEY_STORE, Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse(kept.contains("k3y"))
        assertEquals("k3y", ScoreSettings(context, SecretBox { secret }).key())
    }
}
