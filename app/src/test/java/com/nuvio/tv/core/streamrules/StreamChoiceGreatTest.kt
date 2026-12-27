package com.nuvio.tv.core.streamrules

import com.nuvio.tv.core.streamrules.StreamRulesFixtures.GB
import com.nuvio.tv.core.streamrules.StreamRulesFixtures.stream
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamChoiceGreatTest {
    private val twoHours = 2L * 60 * 60 * 1000
    private val hdrTv = DeviceFacts(hdr = setOf(HdrFormat.HDR10), speedMbps = 100.0, checkedAtMs = 1L)
    private val best = AutoPlayRules(mode = StreamAutoPlayMode.QUALITY_RANK)
    private val web4k = stream("Film.2016.2160p.WEB-DL.HDR10.DDP5.1.H.265-FLUX", sizeBytes = 18 * GB)
    private val web1080 = stream("Film.2016.1080p.WEB-DL.DDP5.1.H.264-FLUX", sizeBytes = 7 * GB)

    private fun rules(
        style: ViewingStyle = ViewingStyle.RECOMMENDED, extra: Map<Trait, Choice> = emptyMap(), device: DeviceFacts = hdrTv, auto: AutoPlayRules = best
    ) = StreamRules(style = style, choices = StylePresets.defaultChoices(style) + extra, autoPlay = auto, device = device)

    private fun great(stream: Stream, rules: StreamRules = rules(), language: String? = null): Boolean {
        val list = StreamChoice.rank(listOf(stream), rules, runtimeMs = twoHours, originalLanguage = language)
        val pick = StreamChoice.pick(list, rules, Purpose.AUTO_PLAY) ?: return false
        return StreamChoice.isGreat(list, pick.stream, rules, language)
    }

    @Test
    fun `a proper file as sharp as the style wants is great`() {
        assertTrue(great(web4k))
        assertTrue(great(web1080, rules(ViewingStyle.HD_1080)))
    }

    @Test
    fun `less sharp than the style wants waits for the other add-ons`() {
        assertFalse(great(web1080))
        assertFalse(great(stream("Film.2016.720p.WEB-DL.DDP5.1.H.264-FLUX", sizeBytes = 3 * GB), rules(ViewingStyle.HD_1080)))
    }

    @Test
    fun `4K without HDR is great only on a TV that is known to have none`() {
        val plain = stream("Film.2016.2160p.WEB-DL.DDP5.1.H.265-FLUX", sizeBytes = 18 * GB)
        assertFalse(great(plain))
        assertTrue(great(plain, rules(device = hdrTv.copy(hdr = emptySet()))))
    }

    @Test
    fun `not ready, too big for the line, recorded in a cinema or badly made is never great`() {
        assertFalse(great(stream("Film.2016.2160p.WEB-DL.HDR10.DDP5.1.H.265-FLUX", sizeBytes = 18 * GB, cache = StreamDebridCacheState.NOT_CACHED)))
        assertFalse(great(web4k, rules(device = hdrTv.copy(speedMbps = 10.0))))
        assertFalse(great(stream("Film.2016.1080p.HDCAM.x264-NoGrp", sizeBytes = 2 * GB), rules(ViewingStyle.HD_1080)))
        assertFalse(great(stream("Film.2016.1080p.HDTV.x264-GRP", sizeBytes = 4 * GB), rules(ViewingStyle.HD_1080)))
    }

    @Test
    fun `another language than the title's own waits`() {
        val german = stream("Film.2016.GERMAN.2160p.WEB-DL.HDR10.DDP5.1.H.265-FLUX", sizeBytes = 18 * GB)
        assertFalse(great(german, language = "en"))
        assertTrue(great(web4k, language = "en"))
    }

    @Test
    fun `what the viewer asked for has to be there`() {
        val wantsRemux = mapOf<Trait, Choice>(Trait.Source(SourceType.REMUX) to Choice.PREFER)
        assertFalse(great(web1080, rules(ViewingStyle.HD_1080, extra = wantsRemux)))
        assertTrue(great(stream("Film.2016.1080p.BluRay.REMUX.AVC.DTS-HD.MA.5.1-FraMeSToR", sizeBytes = 30 * GB), rules(ViewingStyle.HD_1080, extra = wantsRemux)))
    }

    @Test
    fun `only best quality auto play starts early, and not with a source order of the viewer's own`() {
        assertFalse(great(web4k, rules(auto = AutoPlayRules(mode = StreamAutoPlayMode.FIRST_STREAM))))
        val list = StreamChoice.rank(listOf(web4k), rules(), runtimeMs = twoHours)
        assertFalse(StreamChoice.isGreat(list, web1080, rules()))
        assertEquals(500L, StreamChoice.GREAT_GRACE_MS)
    }
}
