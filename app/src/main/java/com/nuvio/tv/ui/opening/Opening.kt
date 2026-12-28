package com.nuvio.tv.ui.opening

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import com.nuvio.tv.R

/**
 * The start of the app: the spotlights lie over everything from the first moment, and open once [pageStands] says that a
 * page is behind them, be it the profiles, the sign-in or Home. A press ends them. Main thread only.
 */
class Opening private constructor(activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val sound = if (OpeningPreferences(activity).sound) runCatching { OpeningSound(activity) }.getOrNull() else null
    private var view: SpotlightView? = SpotlightView(activity, ::started, ::remove)

    /** The dark stage in the app's own window: a page that is quicker than the lights' first picture stays behind it. */
    private var stage: View? = View(activity).apply { setBackgroundResource(R.color.opening_stage) }
    private var startedAt = 0L
    private var opensAt = 0L
    private var stands = false
    private var skipped = false
    private var swallowedKey: Int? = null
    private val lightSound = Runnable { sound?.light() }
    private val tooLong = Runnable { pageStands() }
    private val neverDrawn = Runnable { if (startedAt == 0L) leave() }

    init {
        val whole = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        activity.addContentView(stage, whole)
        activity.addContentView(view, whole)
        main.postDelayed(tooLong, SpotlightTimeline.LongestWaitMs)
    }

    /** A page that can be used is behind the lights. Only the first call counts. */
    fun pageStands() {
        if (stands) return
        stands = true
        main.removeCallbacks(tooLong)
        // Where nothing could be drawn by now, nothing keeps the remote from the page.
        if (startedAt != 0L) open() else main.postDelayed(neverDrawn, DrawnByMs)
    }

    private fun started() {
        startedAt = SpotlightView.nowMs()
        // The lights cover the page now; their first picture may still be on its way to the screen.
        main.postDelayed(::liftStage, StageStaysMs)
        if (skipped) return
        sound?.arrive()
        if (stands) open()
    }

    private fun open() {
        val view = view ?: return
        if (skipped) return
        opensAt = SpotlightTimeline.opensAtMs(startedAt, SpotlightView.nowMs())
        view.open(opensAt)
        main.postDelayed(lightSound, opensAt - SpotlightView.nowMs())
        // The page comes free whatever happens to the drawing.
        main.postDelayed(::remove, opensAt - SpotlightView.nowMs() + (SpotlightTimeline.Opening * 1000).toLong() + 1_500L)
    }

    /**
     * True for a press that only ends the show, with its repeats and its release. Once the light has opened, the press
     * goes to the page as well.
     */
    fun onKey(event: KeyEvent): Boolean {
        if (event.keyCode == swallowedKey) {
            if (event.action == KeyEvent.ACTION_UP) swallowedKey = null
            return true
        }
        if (view == null || event.action != KeyEvent.ACTION_DOWN || (event.isSystem && event.keyCode != KeyEvent.KEYCODE_BACK)) return false
        // Still held from opening the app: neither a wish to skip nor meant for the page.
        if (event.repeatCount > 0) return opensAt == 0L
        val opened = opensAt != 0L && SpotlightView.nowMs() >= opensAt
        skip()
        if (opened) return false
        swallowedKey = event.keyCode
        return true
    }

    private fun liftStage() {
        val gone = stage ?: return
        stage = null
        (gone.parent as? ViewGroup)?.removeView(gone)
    }

    private fun skip() {
        if (skipped) return
        skipped = true
        liftStage()
        main.removeCallbacks(lightSound)
        sound?.stop()
        view?.skip()
        main.postDelayed(::remove, SpotlightTimeline.SkipMs + 300L)
    }

    /** The app leaves the screen: nothing of it plays on. */
    fun leave() {
        sound?.stop()
        remove()
    }

    private fun remove() {
        val gone = view ?: return
        view = null
        liftStage()
        main.removeCallbacks(tooLong)
        main.removeCallbacks(lightSound)
        sound?.end()
        (gone.parent as? ViewGroup)?.removeView(gone)
    }

    companion object {
        private const val DrawnByMs = 2_000L
        private const val StageStaysMs = 150L

        /** Null where it is switched off, in the settings or by Android's own "no animations". */
        fun start(activity: Activity): Opening? {
            val still = runCatching { Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
            if (still || !OpeningPreferences(activity).animation) return null
            return runCatching { Opening(activity) }.getOrNull()
        }
    }
}

/** The page this stands in can be used: two frames later it is drawn, and the light may open onto it. */
@Composable
fun OpeningPageStands() {
    val opening = LocalOpening.current ?: return
    LaunchedEffect(opening) {
        repeat(2) { withFrameNanos { } }
        opening.pageStands()
    }
}

val LocalOpening = staticCompositionLocalOf<Opening?> { null }
