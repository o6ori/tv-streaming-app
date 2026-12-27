package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TestFilmTest {
    @Test fun onlyAFilmAskedForByNameIsPlayed() {
        assertEquals(TestFilm.STEEL, TestFilm.named("steel"))
        assertEquals(TestFilm.BUNNY, TestFilm.named(" BUNNY "))
        assertNull(TestFilm.named(""))
        assertNull(TestFilm.named(null))
        assertNull(TestFilm.named("1"))
    }
}
