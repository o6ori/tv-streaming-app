package com.nuvio.tv.core.performance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalmCollectionTest {
    private val mb = 1024L * 1024

    @Test fun waitsForTheRemoteToRest() {
        assertFalse(CalmCollection.isDue(30 * mb, restedMs = 100))
        assertTrue(CalmCollection.isDue(30 * mb, restedMs = CalmCollection.REST_MS))
        assertFalse("too little to be worth it", CalmCollection.isDue(4 * mb, restedMs = 60_000))
    }

    @Test fun neverWaitsForeverWhileSomeoneKeepsBrowsing() {
        assertTrue(CalmCollection.isDue(CalmCollection.MOST_BYTES, restedMs = 0))
    }
}
