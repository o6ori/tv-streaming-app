package com.nuvio.tv.core.server

import android.app.Application
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Also leaves the pages in build/pictures, to be opened in a browser. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PhonePagesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val folder = File("build/pictures").apply { mkdirs() }

    @Test
    fun `what was typed on the TV cannot become part of the page`() {
        val page = PhonePages.search(context, "w0rd", "\"><script>x</script>")
        File(folder, "phone-search.html").writeText(PhonePages.search(context, "w0rd", "Du"))
        assertFalse("<script>x" in page)
        assertTrue("&quot;&gt;&lt;script&gt;x" in page)
    }

    @Test
    fun `the photo page asks for a picture and says where it stays`() {
        val page = PhonePages.photo(context, "w0rd")
        File(folder, "phone-photo.html").writeText(page)
        assertTrue("type=\"file\"" in page && "image/" in page)
        // Nothing on it comes from another place.
        assertFalse(Regex("https?://").containsMatchIn(page))
    }
}
