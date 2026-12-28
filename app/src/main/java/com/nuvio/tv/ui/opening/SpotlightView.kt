package com.nuvio.tv.ui.opening

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.nuvio.tv.R
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Plays the spotlights on a surface and thread of its own, over the whole app, so that a page being put together on the
 * main thread never holds up a frame. The calls come on the main thread, and so do [onStarted] and [onOver].
 */
@SuppressLint("ViewConstructor")
internal class SpotlightView(context: Context, private val onStarted: () -> Unit, private val onOver: () -> Unit) :
    SurfaceView(context), SurfaceHolder.Callback, Choreographer.FrameCallback {

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("Spotlights", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val drawing = ReentrantLock()

    // Written on the main thread, read on the drawing one.
    @Volatile private var gone = false
    @Volatile private var openAt = 0L
    @Volatile private var skippedAt = 0L

    // Only touched on the drawing thread.
    private var pictures: SpotlightPictures? = null
    private var screen: SpotlightSurface? = null
    private var scene: SpotlightScene? = null
    private var wide = 0
    private var high = 0
    private var ticking = false
    private var startNanos = 0L
    private var lastNanos = 0L
    private val madeMs = nowMs()
    private var firstMs = 0L
    private var frames = 0
    private var late = 0
    private var worstMs = 0f
    private var jumps = ""
    private var over = false

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        handler.post {
            guarded { pictures = SpotlightPictures(checkNotNull(BitmapFactory.decodeResource(resources, R.drawable.opening_logo))) }
        }
    }

    /** The light widens at [atMs] ([System.nanoTime] in milliseconds). */
    fun open(atMs: Long) { openAt = atMs }

    fun skip() { if (skippedAt == 0L) skippedAt = nowMs() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) holder.setFixedSize(LongSide, max(1, (LongSide.toFloat() * h / w).roundToInt()))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        handler.post {
            guarded {
                val pictures = pictures
                if (!gone && !over && pictures != null) {
                    screen = SpotlightSurface(holder.surface).also { wide = it.width; high = it.height }
                    scene = SpotlightScene(pictures)
                    tick()
                }
            }
        }
    }

    /** Runs [work], and without OpenGL ends the show instead of the app. */
    private inline fun guarded(work: () -> Unit): Boolean = try {
        drawing.lock()
        work()
        true
    } catch (error: Throwable) {
        Log.w(Tag, "not drawn", error)
        finish()
        false
    } finally {
        drawing.unlock()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        gone = true
        // A frame being drawn is waited for: it must not lose its surface halfway.
        if (drawing.tryLock(500, TimeUnit.MILLISECONDS)) drawing.unlock()
        handler.post { runCatching { screen?.release() }; screen = null }
        thread.quitSafely()
    }

    private fun tick() {
        if (ticking || over || gone || scene == null) return
        ticking = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        ticking = false
        if (gone || over) return
        if (startNanos == 0L) startNanos = frameTimeNanos else track((frameTimeNanos - lastNanos) / 1_000_000f)
        lastNanos = frameTimeNanos
        val nowMs = frameTimeNanos / 1_000_000
        val opened = if (openAt == 0L) 0f else ((nowMs - openAt) / 1000f).coerceAtLeast(0f)
        val strength = if (skippedAt == 0L) 1f else 1f - (nowMs - skippedAt).toFloat() / SpotlightTimeline.SkipMs
        val drawn = guarded {
            if (!gone) {
                scene?.draw(wide, high, (frameTimeNanos - startNanos) / 1_000_000_000f, opened, strength.coerceIn(0f, 1f))
                check(screen?.show() == true || gone) { "not shown" }
            }
        }
        if (!drawn) return
        if (frames == 0) {
            firstMs = nowMs() - madeMs
            main.post(onStarted)
        }
        frames++
        if (opened >= SpotlightTimeline.Opening || strength <= 0f) finish() else tick()
    }

    private fun track(gapMs: Float) {
        if (gapMs > LateMs) late++
        if (gapMs > JumpMs) jumps += "${(lastNanos - startNanos) / 1_000_000}+${gapMs.roundToInt()} "
        worstMs = max(worstMs, gapMs)
    }

    private fun finish() {
        if (over) return
        over = true
        Log.i(Tag, "first=$firstMs ms frames=$frames late=$late worst=${worstMs.roundToInt()} ms jumps=[${jumps.trim()}] skipped=${skippedAt != 0L} lasted=${(lastNanos - startNanos) / 1_000_000} ms")
        main.post(onOver)
    }

    companion object {
        private const val Tag = "Opening"
        /** Soft light needs no more, and a small box fills it in time. */
        private const val LongSide = 1280
        private const val LateMs = 25f
        private const val JumpMs = 45f
        fun nowMs(): Long = System.nanoTime() / 1_000_000
    }
}
