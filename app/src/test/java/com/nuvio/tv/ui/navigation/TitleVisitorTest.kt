package com.nuvio.tv.ui.navigation

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TitleVisitorTest {
    private class Title : ViewModel() {
        @Volatile var clearedOn: Thread? = null
        val work: Job = viewModelScope.launch { awaitCancellation() }
       
        override fun onCleared() { clearedOn = Thread.currentThread() }
    }

    @Test
    fun `a title that is left ends its work without holding the screen up`() {
        val visitor = TitleVisitor(ApplicationProvider.getApplicationContext(), Bundle())
        val title = Title()
        visitor.viewModelStore.put("title", title)
        visitor.end()
        assertTrue("not while it is being left", title.clearedOn == null)
        val until = System.currentTimeMillis() + 5_000
        while ((title.clearedOn == null || !title.work.isCompleted) && System.currentTimeMillis() < until) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue(title.work.isCancelled)
        assertTrue("the rest is for the screen thread", title.clearedOn === Looper.getMainLooper().thread)
    }

    @Test
    fun `a title whose page is still there keeps its work until the page is gone`() {
        val visitor = TitleVisitor(ApplicationProvider.getApplicationContext(), Bundle())
        val title = Title()
        visitor.viewModelStore.put("title", title)
        visitor.composed(true)
        visitor.end()
        Thread.sleep(50)
        assertFalse(title.work.isCancelled)
    }
}
