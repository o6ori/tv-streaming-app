package com.nuvio.tv.ui.opening

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nuvio.tv.R

/** The two quiet sounds of the start. Held in memory by a [SoundPool], so they come with the picture. Main thread only. */
internal class OpeningSound(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ready = mutableSetOf<Int>()
    private val asked = mutableSetOf<Int>()
    private val streams = mutableListOf<Int>()
    private var over = false
    private val arrive: Int
    private val light: Int

    init {
        pool.setOnLoadCompleteListener { _, sound, status ->
            if (status != 0) return@setOnLoadCompleteListener
            main.post {
                ready += sound
                if (sound in asked) play(sound)
            }
        }
        arrive = pool.load(context.applicationContext, R.raw.opening_arrive, 1)
        light = pool.load(context.applicationContext, R.raw.opening_light, 1)
    }

    fun arrive() = ask(arrive)
    fun light() = ask(light)

    private fun ask(sound: Int) {
        asked += sound
        if (sound in ready) play(sound)
    }

    private fun play(sound: Int) {
        if (over) return
        val stream = pool.play(sound, 1f, 1f, 1, 0, 1f)
        if (stream != 0) streams += stream else Log.w("Opening", "no sound")
    }

    /** Lets what still sounds ring out. */
    fun end() {
        if (over) return
        over = true
        main.postDelayed(pool::release, RingOutMs)
    }

    fun stop() {
        if (over) return
        over = true
        for (step in 1..FadeSteps) main.postDelayed({
            val volume = 1f - step.toFloat() / FadeSteps
            streams.forEach { pool.setVolume(it, volume, volume) }
            if (step == FadeSteps) pool.release()
        }, step * SpotlightTimeline.SkipMs / FadeSteps)
    }

    private companion object {
        const val RingOutMs = 2_500L
        const val FadeSteps = 10
    }
}
