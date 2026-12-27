package com.nuvio.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BreakOnPurposeTest {
    private val fine = DataSource.Factory {
        object : DataSource {
            override fun open(dataSpec: DataSpec) = C.LENGTH_UNSET.toLong()
            override fun read(buffer: ByteArray, offset: Int, length: Int) = length
            override fun addTransferListener(transferListener: TransferListener) = Unit
            override fun getUri(): Uri? = null
            override fun close() = Unit
        }
    }
    private fun at(position: Long) = DataSpec.Builder().setUri("https://a/1").setPosition(position).build()

    @Test
    fun `nothing is broken unless it is asked for`() {
        assertNull(BreakOnPurpose.parse(null))
        assertNull(BreakOnPurpose.parse(""))
        assertNull(BreakOnPurpose.parse("0"))
    }

    @Test
    fun `only the first links break`() {
        val breaker = BreakOnPurpose.parse("start:2")!!
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { breaker.wrap(fine, "https://a/1").createDataSource().open(at(0)) }
        breaker.wrap(fine, "https://a/2")
        assertSame(fine, breaker.wrap(fine, "https://a/3"))
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { breaker.wrap(fine, "https://a/1").createDataSource().open(at(0)) }
    }

    @Test
    fun `a film can break or end half way`() {
        val buffer = ByteArray(16)
        val dies = BreakOnPurpose.parse("middle")!!.wrap(fine, "https://a/1").createDataSource()
        // Far into the film: what counts is how much was read, so a film gone on with breaks too.
        dies.open(at(BreakOnPurpose.AFTER_BYTES * 5))
        val all = BreakOnPurpose.AFTER_BYTES.toInt()
        assertEquals(all, dies.read(buffer, 0, all))
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { dies.read(buffer, 0, 16) }
        val ends = BreakOnPurpose.parse("short")!!.wrap(fine, "https://a/1").createDataSource()
        ends.open(at(BreakOnPurpose.AFTER_BYTES))
        assertEquals(C.RESULT_END_OF_INPUT, ends.read(buffer, 0, 16))
    }
}
