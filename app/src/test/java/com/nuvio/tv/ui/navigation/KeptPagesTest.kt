package com.nuvio.tv.ui.navigation

import androidx.lifecycle.Lifecycle
import com.nuvio.tv.core.player.BufferSizing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class KeptPagesTest {
    private val kept = KeptPages()

    @Test fun aCoveredPageStaysAndIsTheSameOneOnReturn() {
        val visit = Any()
        val home = kept.arrive("home", visit)
        home.follow(Lifecycle.State.RESUMED)
        kept.leave(home, visit)
        assertFalse(home.shown)
        assertEquals(Lifecycle.State.CREATED, home.lifecycle.currentState)
        assertSame(home, kept.arrive("home", visit))
        assertTrue(home.shown)
    }

    @Test fun aVisitThatEndsLateDoesNotHideThePageOpenedAgain() {
        val first = Any()
        val movies = kept.arrive("movies", first)
        kept.arrive("movies", Any())
        kept.leave(movies, first)
        assertTrue(movies.shown)
    }

    @Test fun anEndedVisitDoesNotEndThePage() {
        val page = kept.arrive("movies", Any())
        page.follow(Lifecycle.State.DESTROYED)
        assertEquals(Lifecycle.State.CREATED, page.lifecycle.currentState)
    }

    @Test fun duringAFadeOnlyThePageThatCameLastIsInFront() {
        val visit = Any()
        val home = kept.arrive("home", visit)
        assertFalse(home.fadesIn)
        val movies = kept.arrive("movies", Any())
        assertTrue(movies.fadesIn)
        assertFalse(kept.isFront(home))
        assertTrue(kept.isFront(movies))
        kept.leave(home, visit)
        assertTrue(kept.isFront(movies))
    }

    @Test fun droppingFreesHiddenPagesOnly() {
        val visit = Any()
        val home = kept.arrive("home", visit)
        val movies = kept.arrive("movies", Any())
        kept.leave(home, visit)
        kept.dropHidden()
        assertEquals(listOf(movies), kept.pages.toList())
        assertEquals(Lifecycle.State.DESTROYED, home.lifecycle.currentState)
        assertNotSame(home, kept.arrive("home", visit))
    }

    @Test fun aPreparedPageIsBuiltButNotShownUntilItIsOpened() {
        kept.arrive("home", Any())
        kept.prepare("movies")
        kept.prepare("home")
        val movies = kept.pages.single { it.key == "movies" }
        assertFalse(movies.shown)
        assertEquals(Lifecycle.State.CREATED, movies.lifecycle.currentState)
        assertSame(movies, kept.arrive("movies", Any()))
        assertTrue(movies.fadesIn)
        assertEquals(2, kept.pages.size)
    }

    @Test fun shortOfMemoryBehindATitleThePageBackLeadsToStays() {
        val visit = Any()
        val home = kept.arrive("home", visit)
        kept.prepare("movies")
        kept.leave(home, visit)
        kept.dropSpare()
        assertEquals(listOf(home), kept.pages.toList())
        kept.prepare("movies")
        assertEquals("not built again only to be let go again", listOf(home), kept.pages.toList())
        kept.arrive("home", visit)
        val movies = kept.arrive("movies", Any())
        kept.leave(home, visit)
        kept.dropSpare()
        assertEquals("another page is on screen: nothing else needs to stay", listOf(movies), kept.pages.toList())
    }

    @Test fun wellAfterAShortagePagesAreBuiltBeforehandAgain() {
        kept.arrive("home", Any())
        kept.prepare("movies", nowMs = 1_000)
        kept.dropSpare(nowMs = 2_000)
        kept.prepare("movies", nowMs = 62_000)
        assertEquals("a minute later it could be let go again at once", 1, kept.pages.size)
        kept.prepare("movies", nowMs = 302_000)
        assertEquals(2, kept.pages.size)
    }

    /** The numbers of the 1 GB stick: Android calls its memory critical all day long, because no other app is left asleep in it. */
    @Test fun whatIsFreeDecidesAndNotTheWarning() {
        fun free(mb: Long) = BufferSizing.FreeMemory(mb * 1024 * 1024, 216L * 1024 * 1024, lowMemory = mb < 243)
        assertTrue("at rest on Home", roomForPages(free(309)))
        assertTrue("under the line for building more, not yet for letting go", roomForPages(free(230)))
        assertFalse(roomForPages(free(200)))
        assertFalse("nothing known", roomForPages(null))
    }

    @Test fun aTitleMadeReadyGoesFirstWhenMemoryIsShortAndHomeStays() {
        val visit = Any()
        val home = kept.arrive("home", visit)
        var dropped = 0
        kept.prepareTitle("title:1") { dropped++ }
        kept.dropSpare()
        assertEquals(listOf(home), kept.pages.toList())
        assertEquals(1, dropped)
        kept.prepareTitle("title:2") {}
        val title = kept.arrive("title:2", visit)
        kept.leave(home, visit)
        kept.dropSpare()
        assertEquals(listOf(home, title), kept.pages.toList())
    }

    @Test fun aTitlePageThatIsLeftIsOutOfSightAtOnceAndEndsLater() {
        val visit = Any()
        kept.prepareTitle("title:1") {}
        val title = kept.arrive("title:1", visit)
        kept.leave(title, visit)
        assertFalse(title.shown)
        assertEquals(listOf(title), kept.pages.toList())
        assertSame("back from its sources", title, kept.arrive("title:1", visit))
        kept.clearOne()
        assertEquals("it is in use again", listOf(title), kept.pages.toList())
        kept.leave(title, visit)
        kept.clearOne()
        assertEquals(emptyList<KeptPage>(), kept.pages.toList())
        assertEquals(Lifecycle.State.DESTROYED, title.lifecycle.currentState)
    }

    @Test fun settingsStaysBehindThePagesItOpensAndGoesWhenItsVisitEnds() {
        val visit = Any()
        kept.prepare("settings")
        val settings = kept.arrive("settings", visit)
        kept.leave(settings, visit)
        assertSame("back from Add-ons", settings, kept.arrive("settings", visit))
        kept.visitEnded(settings, visit)
        assertTrue("still on screen", settings in kept.pages)
        kept.leave(settings, visit)
        kept.visitEnded(settings, visit)
        assertEquals(emptyList<KeptPage>(), kept.pages.toList())
    }

    @Test fun moviesStaysWhenItsVisitEnds() {
        val visit = Any()
        val movies = kept.arrive("movies", visit)
        kept.leave(movies, visit)
        kept.visitEnded(movies, visit)
        assertEquals(listOf(movies), kept.pages.toList())
    }
}
