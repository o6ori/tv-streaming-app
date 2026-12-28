package com.nuvio.tv.smoke

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.account.SignInGate
import com.nuvio.tv.core.setup.FirstRunStatus
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.backupOnboardingStore
import com.nuvio.tv.launcher.AppIconDefault
import com.nuvio.tv.ui.opening.OpeningPreferences
import com.squareup.moshi.Moshi
import java.io.File
import java.io.PrintStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowNetworkCapabilities

/** The real app, dependency graph and all, walked with the remote. Keeps pictures of what the TV shows. */
abstract class AppWalk {
    /** [firstRun] null leaves what is stored. */
    internal fun walk(
        addon: () -> PretendAddon = { PretendAddon() },
        firstRun: FirstRunStatus? = FirstRunStatus.OVER,
        skipped: Set<String> = emptySet(),
        /** Whether the app asks to sign in, as it does for everyone; the other walks go past it. */
        signsIn: Boolean = false,
        /** The spotlights at the start; a press ends them instead of reaching the page, so the other walks go without. */
        opening: Boolean = false,
        /** Whether it starts on the profiles, as it does for everyone; the other walks go straight to Home. */
        profiles: Boolean = false,
        steps: (ActivityScenario<AppIconDefault>) -> Unit
    ) {
        if (!signsIn) System.setProperty(SignInGate.TEST_WITHOUT, "yes") else System.clearProperty(SignInGate.TEST_WITHOUT)
        OpeningPreferences(RuntimeEnvironment.getApplication()).animation = opening
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // Kept for as long as the process runs: the last walk's sources, whose server is gone.
        com.nuvio.tv.core.stream.StreamPrefetchCache.updatePolicy(profile = -1, enabled = false)
        // The native graphics look up buffer classes on whichever thread touches them first, and abort off the main one.
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
            .copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
        ShadowLog.stream = PrintStream(File("build/pictures/log.txt").apply { parentFile!!.mkdirs() })
        val memory = RuntimeEnvironment.getApplication().getSystemService(ActivityManager::class.java)
        shadowOf(memory).setMemoryClass(256)
        goOnline()
        runBlocking {
            ProfileDataStore(RuntimeEnvironment.getApplication(), Moshi.Builder().build()).run {
                setActiveProfile(1)
                setRememberLastProfileEnabled(!profiles)
            }
        }
        firstRun?.let { status ->
            runBlocking {
                RuntimeEnvironment.getApplication().backupOnboardingStore().edit {
                    it.clear()
                    it[stringPreferencesKey("first_run_status")] = status.name
                    it[stringSetPreferencesKey("first_run_skipped")] = skipped
                }
            }
        }
        Rebuilds.install()
        try {
            addon().use { addon ->
                // Home comes to rest by itself, and hours pass until it does; the first run's page never does.
                if (firstRun == FirstRunStatus.RUNNING) pauseFramesOnceShown()
                ActivityScenario.launch(AppIconDefault::class.java).use { app ->
                    pauseFrames()
                    app.onActivity {
                        runBlocking { it.addonRepository.addAddon(addon.url) }
                    }
                    app.settle(90)
                    steps(app)
                }
            }
        } finally {
            com.nuvio.tv.ui.navigation.RemoteIdle.lastKeyAtMs = 0L
        }
    }

    /**
     * Sixty frames a second that follow the clock. By default a frame moves the clock on itself, so an animation would run
     * to its end without a single draw in between.
     */
    private fun pauseFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    /**
     * The launch waits until nothing is left to draw, and the first run's page always has more. The window still
     * needs its first frame, or there is nothing to launch into.
     */
    private fun pauseFramesOnceShown() {
        RuntimeEnvironment.getApplication().registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) {
                activity.window.decorView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) = pauseFrames()
                    override fun onViewDetachedFromWindow(view: View) = Unit
                })
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private fun goOnline() {
        val networks = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val online = ShadowNetworkCapabilities.newInstance()
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(online).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        shadowOf(networks).setNetworkCapabilities(networks.activeNetwork, online)
    }

    /** Lets the app run for [steps]. It draws as it goes, as a TV would: some work waits for a drawn frame. */
    protected fun ActivityScenario<out MainActivity>.settle(steps: Int) = repeat(steps) { step ->
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        if (step % 2 == 1) onActivity { it.window.decorView.draw(scratch) }
        Thread.sleep(20)
    }

    private var presses = 0

    private val scratch by lazy { Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)) }

    protected fun ActivityScenario<out MainActivity>.press(key: Int, thenWait: Int, steps: Int = 8 + thenWait) {
        Rebuilds.start()
        onActivity {
            it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        }
        settle(steps)
        val name = "%02d-%s".format(++presses, KeyEvent.keyCodeToString(key).substringAfterLast('_').lowercase())
        File("build/pictures/rebuilt-$name.txt").writeText(Rebuilds.stop())
    }

    protected fun ActivityScenario<out MainActivity>.picture(name: String) = onActivity {
        Log.i("PICTURE", "$name windowFocus=${it.hasWindowFocus()} touch=${it.window.decorView.isInTouchMode} focus=${it.currentFocus}")
        it.window.decorView.savePicture(name)
    }

    /** The same for the pop-up on top, which has a window of its own. */
    protected fun ActivityScenario<out MainActivity>.pressInPopUp(key: Int, thenWait: Int) {
        onActivity {
            val popUp = checkNotNull(ShadowDialog.getLatestDialog())
            popUp.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            popUp.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        }
        settle(8 + thenWait)
    }

    protected fun ActivityScenario<out MainActivity>.pictureOfPopUp(name: String) = onActivity {
        checkNotNull(ShadowDialog.getLatestDialog()?.window).decorView.savePicture(name)
    }
}

internal fun View.savePicture(name: String) {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    draw(Canvas(bitmap))
    val file = File("build/pictures/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
