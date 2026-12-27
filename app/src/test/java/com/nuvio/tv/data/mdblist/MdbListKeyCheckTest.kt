package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.remote.api.MDBListApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class MdbListKeyCheckTest {
    private val api = mockk<MDBListApi>()
    private val settings = mockk<MDBListSettingsDataStore>(relaxed = true)
    private val check = MdbListKeyCheck(api, settings)

    @Test
    fun `a key that works is kept and turns the scores on`() = runTest {
        coEvery { api.getUser("abc") } returns Response.success(mockk())
        assertEquals(SetupAnswer.SAVED, check.save(" abc "))
        coVerify { settings.setApiKey("abc"); settings.setEnabled(true) }
    }

    @Test
    fun `a key that was refused or could not be tried is not kept`() = runTest {
        coEvery { api.getUser("bad") } returns Response.error(403, "".toResponseBody(null))
        coEvery { api.getUser("offline") } throws IOException()
        assertEquals(SetupAnswer.REFUSED, check.save("bad"))
        assertEquals(SetupAnswer.UNREACHABLE, check.save("offline"))
        assertEquals(SetupAnswer.WRONG_SHAPE, check.save("two words"))
        coVerify(exactly = 0) { settings.setApiKey(any()); settings.setEnabled(any()) }
    }
}
