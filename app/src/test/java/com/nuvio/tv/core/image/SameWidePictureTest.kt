package com.nuvio.tv.core.image

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SameWidePictureTest {
    @Test
    fun `the same picture is worked on by one at a time`() = runTest {
        var now = 0
        var most = 0
        val asked = List(3) {
            async {
                SameWidePicture.oneAtATime("a") {
                    most = maxOf(most, ++now)
                    delay(50)
                    now--
                    it
                }
            }
        }
        assertEquals(listOf(0, 1, 2), asked.awaitAll())
        assertEquals(1, most)
    }

    @Test
    fun `other pictures do not wait`() = runTest {
        val slow = launch { SameWidePicture.oneAtATime("a") { delay(10_000) } }
        runCurrent()
        var done = false
        launch { SameWidePicture.oneAtATime("b") { done = true } }
        runCurrent()
        assertTrue(done)
        slow.cancelAndJoin()
    }

    @Test
    fun `one called off lets the next go on`() = runTest {
        val first = launch { SameWidePicture.oneAtATime("a") { delay(10_000) } }
        runCurrent()
        var done = false
        launch { SameWidePicture.oneAtATime("a") { done = true } }
        first.cancelAndJoin()
        runCurrent()
        assertTrue(done)
    }
}
