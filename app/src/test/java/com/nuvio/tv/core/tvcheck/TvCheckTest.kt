package com.nuvio.tv.core.tvcheck

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.assessment.AssessmentApplyPlan
import com.nuvio.tv.core.assessment.AssessmentInputs
import com.nuvio.tv.core.formatcheck.AudioRoute
import com.nuvio.tv.core.formatcheck.ClipResult
import com.nuvio.tv.core.formatcheck.FormatCheckCatalog
import com.nuvio.tv.core.formatcheck.FormatCheckEnd
import com.nuvio.tv.core.formatcheck.FormatCheckStore
import com.nuvio.tv.core.formatcheck.FormatFamily
import com.nuvio.tv.core.formatcheck.FormatVerdict
import com.nuvio.tv.core.formatcheck.SavedFormatCheck
import com.nuvio.tv.core.formatcheck.StreamAction
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.streamrules.DeviceFactsBuilder
import com.nuvio.tv.core.streamrules.ScreenFacts
import com.nuvio.tv.core.streamrules.StreamChoice
import com.nuvio.tv.core.streamrules.StreamRules
import com.nuvio.tv.core.streamrules.StreamRulesFixtures
import com.nuvio.tv.core.streamrules.ViewingStyle
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.StreamChoiceSettingsDataStore
import com.nuvio.tv.ui.screens.tvcheck.noteText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class TvCheckTest {
    private val context: android.app.Application = ApplicationProvider.getApplicationContext()

    private class MemoryStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(data.value).also { data.value = it } }
    }

    private class Stores(val player: PlayerSettingsDataStore, val choice: StreamChoiceSettingsDataStore, val raw: List<MemoryStore>)

    private fun withStores(block: suspend (Stores) -> Unit) = runBlocking {
        val playerStore = MemoryStore()
        val choiceStore = MemoryStore()
        val manager = mockk<ProfileManager>()
        every { manager.activeProfileId } returns MutableStateFlow(0)
        val factory = mockk<ProfileDataStoreFactory>()
        every { factory.get(0, "player_settings") } returns playerStore
        every { factory.get(0, StreamChoiceSettingsDataStore.FEATURE) } returns choiceStore
        every { factory.get(0, "playback_diagnostics") } returns MemoryStore()
        val player = PlayerSettingsDataStore(factory, manager, mockk(relaxed = true))
        try {
            withTimeout(5_000) { playerStore.data.first { it[booleanPreferencesKey("migration_target_buffer_size_reduced_done")] == true } }
            block(Stores(player, StreamChoiceSettingsDataStore(factory, manager), listOf(playerStore, choiceStore)))
        } finally {
            (PlayerSettingsDataStore::class.java.getDeclaredField("ioScope").apply { isAccessible = true }.get(player) as CoroutineScope).cancel()
        }
    }

    private suspend fun tune(player: PlayerSettingsDataStore): TvSuggestion.Tune {
        val (settings, played) = player.assessmentInputValuesForProfile(0).first()
        return TvSuggestion.Tune(
            TunePlan(AssessmentApplyPlan(vodCacheEnabled = !settings.vodCacheEnabled, stripHdr10PlusSei = !settings.stripHdr10PlusSei), null, 512, 0, AssessmentInputs.capture(settings, played), listOf("Cache"))
        )
    }

    @Test
    fun `apply then undo restores every value`() = withStores { s ->
        // As a person who already hid a format and has an earlier sound choice.
        val earlier = "route::AC3"
        s.player.recordAudioRejection("route", "AC3")
        FormatCheckStore.saveRules(context, mapOf(FormatFamily.AV1 to StreamAction.HIDE), listOf(earlier))
        val before = s.player.playerSettings.first()
        val styleBefore = s.choice.settings.first()
        val rejectedBefore = s.raw[0].data.value.asMap().filterKeys { "rejection" in it.name }
        val applier = TvCheckApplier(context, s.choice, s.player)
        assertFalse(applier.canUndo.first())

        assertTrue(
            applier.apply(
                listOf(
                    TvSuggestion.Style(ViewingStyle.LOW_POWER), TvSuggestion.MarkFormat(FormatFamily.AV1), TvSuggestion.MarkFormat(FormatFamily.VC1),
                    TvSuggestion.DecodeSound(AudioRoute.TRUEHD, "route"), tune(s.player)
                )
            )
        )
        assertEquals(ViewingStyle.LOW_POWER, s.choice.settings.first().style)
        assertEquals(mapOf(FormatFamily.AV1 to StreamAction.HIDE, FormatFamily.VC1 to StreamAction.WARN), FormatCheckStore.rules(context).first())
        assertEquals(listOf(earlier, "route::TRUEHD"), FormatCheckStore.appliedAudio(context).first())
        assertNotEquals(before.vodCacheEnabled, s.player.playerSettings.first().vodCacheEnabled)
        assertTrue(applier.canUndo.first())

        assertTrue(applier.undo())
        assertEquals(before, s.player.playerSettings.first())
        assertEquals(styleBefore, s.choice.settings.first())
        assertEquals(mapOf(FormatFamily.AV1 to StreamAction.HIDE), FormatCheckStore.rules(context).first())
        assertEquals(listOf(earlier), FormatCheckStore.appliedAudio(context).first())
        assertEquals(rejectedBefore, s.raw[0].data.value.asMap().filterKeys { "rejection" in it.name })
        assertFalse(applier.canUndo.first())
    }

    @Test
    fun `a setting changed since the check stops the whole apply`() = withStores { s ->
        val tune = tune(s.player)
        s.player.setStripHdr10PlusSei(!s.player.playerSettings.first().stripHdr10PlusSei)
        val applier = TvCheckApplier(context, s.choice, s.player)
        assertFalse(applier.apply(listOf(TvSuggestion.Style(ViewingStyle.LOW_POWER), tune)))
        assertEquals(null, s.choice.settings.first().style)
        assertFalse(applier.canUndo.first())
    }

    private class Parts(
        val end: FormatCheckEnd = FormatCheckEnd.DONE,
        val online: Boolean = true,
        val played: Boolean = true,
        val hangAtSpeed: Boolean = false
    ) : TvCheckParts {
        val called = mutableListOf<String>()
        override suspend fun formats() = end.also { called += "formats" }
        override suspend fun speed(): Boolean {
            called += "speed"
            if (hangAtSpeed) awaitCancellation()
            return online
        }
        override suspend fun hasLastPlayed() = played
        override suspend fun tune(): TunePlan? = null.also { called += "tune" }
        override suspend fun suggestions(tune: TunePlan?): List<TvSuggestion> =
            listOf(TvSuggestion.Style(ViewingStyle.RECOMMENDED)).also { called += "suggestions" }
    }

    @Test
    fun `it runs formats, speed, tuning, and then suggests`() = runBlocking {
        val parts = Parts()
        val runner = TvCheckRunner(parts).also { it.run() }
        assertEquals(listOf("formats", "speed", "tune", "suggestions"), parts.called)
        assertEquals(TvCheckStep.READY, runner.state.value.step)
        assertEquals(emptySet<TvCheckNote>(), runner.state.value.notes)
    }

    @Test
    fun `stopping during the clips or the speed test suggests nothing`() = runBlocking {
        val first = Parts(end = FormatCheckEnd.STOPPED)
        val stopped = TvCheckRunner(first).also { it.run() }
        assertEquals(listOf("formats"), first.called)
        assertEquals(TvCheckState(notes = setOf(TvCheckNote.STOPPED)), stopped.state.value)

        val second = TvCheckRunner(Parts(hangAtSpeed = true))
        val job = launch(start = CoroutineStart.UNDISPATCHED) { second.run() }
        assertEquals(TvCheckStep.SPEED, second.state.value.step)
        job.cancel()
        second.stopped()
        assertEquals(TvCheckState(notes = setOf(TvCheckNote.STOPPED)), second.state.value)
    }

    @Test
    fun `no signal and nothing played each have a plain message, and the rest still shows`() = runBlocking {
        val parts = Parts(online = false, played = false)
        val runner = TvCheckRunner(parts).also { it.run() }
        assertEquals(listOf("formats", "speed", "suggestions"), parts.called)
        assertEquals(setOf(TvCheckNote.NO_INTERNET, TvCheckNote.NOTHING_PLAYED), runner.state.value.notes)
        val texts = TvCheckNote.entries.map { context.getString(noteText(it)) }
        assertEquals(texts.size, texts.toSet().size)
        assertTrue(texts.all { it.isNotBlank() && it.endsWith(".") })
    }

    @Test
    fun `a sound that failed is only suggested on the connection it was tested on`() {
        val failed = FormatCheckCatalog.clips.filter { it.audioRoute == AudioRoute.TRUEHD }.map { ClipResult(it.id, FormatVerdict.FAILED) }
        val saved = SavedFormatCheck(1L, false, "hdmi", failed)
        fun on(route: String?) = TvSuggestions.from(null, null, saved, route, null).filterIsInstance<TvSuggestion.DecodeSound>()
        assertEquals(listOf(TvSuggestion.DecodeSound(AudioRoute.TRUEHD, "hdmi")), on("hdmi"))
        assertEquals(emptyList<TvSuggestion>(), on("bluetooth"))
    }

    @Test
    fun `a TV without Dolby Vision ranks a Dolby Vision only source lower`() {
        val list = listOf(
            StreamRulesFixtures.stream("Film.2016.2160p.WEB-DL.DV.H.265-FLUX", "AIOStreams"),
            StreamRulesFixtures.stream("Film.2016.2160p.WEB-DL.HDR10.H.265-FLUX", "AIOStreams")
        )
        fun first(dolbyVision: Boolean): String? {
            val screen = ScreenFacts(known = true, dolbyVision = dolbyVision, hdr10 = true, hdr10Plus = false, hlg = true)
            val facts = DeviceFactsBuilder.build(null, screen, null, null, lowMemory = false, capturedAtMs = 1L)
            return StreamChoice.rank(list, StreamRules(style = ViewingStyle.RECOMMENDED, device = facts)).shown.first().stream.name
        }
        assertEquals(list[0].name, first(dolbyVision = true))
        assertEquals(list[1].name, first(dolbyVision = false))
    }
}
