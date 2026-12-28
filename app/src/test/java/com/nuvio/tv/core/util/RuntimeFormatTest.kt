package com.nuvio.tv.core.util

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RuntimeFormatTest {
    @Test fun `a length asked for again reads the same, in each language`() {
        val english = listOf(45, 60, 80, 45).map { formatRuntimeMinutes(it, Locale.ENGLISH) }
        assertEquals(listOf("45m", "1h", "1h 20m", "45m"), english)
        val russian = formatRuntimeMinutes(80, Locale("ru"))
        assertNotEquals("1h 20m", russian)
        assertEquals("1h 20m", formatRuntimeMinutes(80, Locale.ENGLISH))
        assertEquals(russian, formatRuntimeMinutes(80, Locale("ru")))
    }

    @Test fun `no length, no label`() {
        assertNull(formatRuntimeMinutes(0))
        assertNull(formatRuntimeMinutes(-5))
    }
}
