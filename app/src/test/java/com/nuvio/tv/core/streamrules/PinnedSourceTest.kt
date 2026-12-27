package com.nuvio.tv.core.streamrules

import com.nuvio.tv.data.local.PinnedSourceStore
import com.nuvio.tv.data.local.StreamAutoPlayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinnedSourceTest {
    private val list = StreamRulesFixtures.filmList()
    private val flux1080 = SourcePin("FLUX", "AIOStreams", 1080)

    private fun rules(pin: SourcePin?, style: ViewingStyle = ViewingStyle.RECOMMENDED, mode: StreamAutoPlayMode = StreamAutoPlayMode.QUALITY_RANK) =
        StreamRules(style = style, pin = pin, autoPlay = AutoPlayRules(mode = mode))

    @Test
    fun `the pin wins over the rules, with every style and with today's settings`() {
        for (style in ViewingStyle.entries) {
            val picked = StreamChoice.choose(list, rules(flux1080, style), Purpose.AUTO_PLAY)
            assertEquals(style.name, "Film.2016.1080p.WEB-DL.DDP5.1.H.264-FLUX", picked?.name)
        }
    }

    @Test
    fun `the reason says so`() {
        val rules = rules(flux1080)
        val pick = StreamChoice.pick(StreamChoice.rank(list, rules), rules, Purpose.PLAY_BEST)
        assertEquals(ReasonKind.PINNED, pick?.reasons?.first()?.kind)
    }

    @Test
    fun `a pin that is no longer there falls back to the rules`() {
        val gone = SourcePin("GONE", "AIOStreams", 1080)
        assertEquals(StreamChoice.choose(list, rules(null), Purpose.AUTO_PLAY), StreamChoice.choose(list, rules(gone), Purpose.AUTO_PLAY))
    }

    @Test
    fun `a pinned source that failed is not tried again`() {
        val first = StreamChoice.choose(list, rules(flux1080), Purpose.FALLBACK)!!
        val next = StreamChoice.choose(list.filter { it !== first }, rules(flux1080), Purpose.FALLBACK, PickContext(tried = setOf(first)))
        assertTrue(next != null && next !== first)
    }

    @Test
    fun `the same group in another quality or addon is still that source`() {
        val moved = listOf(
            StreamRulesFixtures.stream("Show.S01E02.2160p.WEB-DL.H.265-NTb", "Other"),
            StreamRulesFixtures.stream("Show.S01E02.720p.WEB-DL.H.264-FLUX", "Other")
        )
        assertEquals(moved[1], flux1080.findIn(moved))
    }

    @Test
    fun `with auto play off nothing starts by itself`() {
        assertNull(StreamChoice.choose(list, rules(flux1080, ViewingStyle.CUSTOM, StreamAutoPlayMode.MANUAL), Purpose.AUTO_PLAY))
    }

    @Test
    fun `a pin for a show carries to its next episode`() {
        val one = TitleRef("series", "tt1", "tt1:1:1", 1, 1, anime = false)
        assertEquals(one.pinKey, one.copy(videoId = "tt1:1:2", episode = 2).pinKey)
        assertEquals("tt1", one.copy(contentId = null).pinKey)
        assertEquals("tt9", TitleRef("movie", null, "tt9", null, null, anime = false).pinKey)
    }

    @Test
    fun `a pin is read back as it was saved`() {
        for (pin in listOf(flux1080, SourcePin(null, "Addon", null))) {
            assertEquals(pin, PinnedSourceStore.decode(PinnedSourceStore.encode(pin)))
        }
        assertNull(PinnedSourceStore.decode("nonsense"))
    }
}
