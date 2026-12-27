package com.nuvio.tv.core.server

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SetupWebPageTest {
    // Trakt gives new apps no secret, and advises against one in an app on a TV.
    @Test
    fun `the page asks for Trakt's id and for no secret`() {
        val page = SetupWebPage.html(ApplicationProvider.getApplicationContext<Context>(), setOf(SetupSection.TRACKERS), "token")
        assertTrue("""<input id="trakt" """ in page)
        assertTrue("({ service: 'trakt', id })" in page)
        assertFalse(page.contains("client secret", ignoreCase = true))
        assertFalse("both codes" in page)
        // The page's script must not reach for the field that is gone.
        assertFalse("trakt-id" in page)
    }
}
