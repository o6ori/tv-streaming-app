package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameNeighboursTest {
    @Test
    fun `the next title comes first, then the one behind, then one further on`() {
        assertEquals(listOf(6, 4, 7), frameNeighbours(index = 5, count = 20, previous = 4))
    }

    @Test
    fun `going back turns it round`() {
        assertEquals(listOf(4, 6, 3), frameNeighbours(index = 5, count = 20, previous = 6))
    }

    @Test
    fun `at the end of a row its beginning is next, and nothing lies before the beginning`() {
        assertEquals(listOf(0, 18, 1), frameNeighbours(index = 19, count = 20, previous = 18))
        assertEquals(listOf(1, 2), frameNeighbours(index = 0, count = 20, previous = -1))
    }

    @Test
    fun `short rows name each title once`() {
        assertEquals(listOf(0), frameNeighbours(index = 1, count = 2, previous = 0))
        assertEquals(emptyList<Int>(), frameNeighbours(index = 0, count = 1, previous = -1))
    }

    @Test
    fun `someone going down the rows most likely goes on down`() {
        val along = listOf("next", "behind", "further")
        assertEquals(listOf("below", "next", "above", "behind", "further"), likeliestTitles(along, "above", "below", rowsMoved = 1))
        assertEquals(listOf("above", "next", "below", "behind", "further"), likeliestTitles(along, "above", "below", rowsMoved = -1))
    }

    @Test
    fun `someone going along a row most likely stays in it`() {
        assertEquals(listOf("next", "behind", "further", "below", "above"),
            likeliestTitles(listOf("next", "behind", "further"), "above", "below", rowsMoved = 0))
    }

    @Test
    fun `the first and the last row have only one neighbour`() {
        assertEquals(listOf("next", "below"), likeliestTitles(listOf("next"), null, "below", rowsMoved = -1))
        assertEquals(listOf("next", "above"), likeliestTitles(listOf("next"), "above", null, rowsMoved = 1))
    }

    @Test
    fun `it knows whether the last step was to another row`() {
        val way = RowsWay()
        assertEquals("nothing came before the first title", 0, way.moved(row = 4, index = 0))
        assertEquals(1, way.moved(row = 5, index = 0))
        assertEquals("the same title again changes nothing", 1, way.moved(row = 5, index = 0))
        assertEquals("a step along the row", 0, way.moved(row = 5, index = 1))
        assertEquals(-1, way.moved(row = 4, index = 0))
    }
}
