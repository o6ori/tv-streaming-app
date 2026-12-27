package com.nuvio.tv.ui.screens.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.ArcNotice

private const val TAG = "SearchVoice"
private const val VOICE_SEARCH_PAUSE_MS = 2_000L

internal fun voiceSearchWords(final: String?, partial: String): String =
    final?.withoutBidiMarks()?.trim()?.takeIf(String::isNotEmpty) ?: partial.withoutBidiMarks().trim()

private fun String.withoutBidiMarks(): String = replace("\u200E", "").replace("\u200F", "")

internal fun voiceSearchWordsOnError(error: Int, partial: String): String? = when (error) {
    SpeechRecognizer.ERROR_CLIENT,
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> null
    else -> partial.withoutBidiMarks().trim().takeIf(String::isNotEmpty)
}

/** Searching by voice: whether it listens, how loud it hears, and the words so far. */
@Stable
internal class SearchVoice(private val context: Context, private val recognizer: SpeechRecognizer) {
    var listening by mutableStateOf(false)
        private set
    /** 0 for silence to 1 for loud. */
    var loudness by mutableFloatStateOf(0f)
        private set
    var heard by mutableStateOf("")
        private set
    var onWords: (String) -> Unit = {}
    var askPermission: () -> Unit = {}
    private val attempt = VoiceTry()

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermission()
            return
        }
        listening = true
        heard = ""
        runCatching {
            recognizer.cancel()
            attempt.start(SystemClock.elapsedRealtime())
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, VOICE_SEARCH_PAUSE_MS)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, VOICE_SEARCH_PAUSE_MS)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                }
            )
        }.onFailure {
            listening = false
            say(R.string.search_voice_unavailable)
        }
    }

    fun permission(granted: Boolean) = if (granted) start() else say(R.string.search_voice_mic_permission)

    private fun say(text: Int) = ArcNotice.makeText(context, context.getString(text), Toast.LENGTH_SHORT).show()

    private fun rest(outcome: String) {
        listening = false
        loudness = 0f
        heard = ""
        Log.i(TAG, attempt.line(outcome, SystemClock.elapsedRealtime()))
    }

    private fun deliver(words: String) = if (words.isBlank()) say(R.string.search_voice_no_speech) else onWords(words)

    val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = attempt.ready()
        override fun onBeginningOfSpeech() = attempt.speech()
        override fun onRmsChanged(rmsdB: Float) {
            attempt.rms(rmsdB)
            // Typical values: -2 (silence) to 10 (loud).
            loudness = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            val soFar = voiceSearchWordsOnError(error, heard)
            rest("error $error")
            if (soFar != null) return deliver(soFar)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> say(R.string.search_voice_no_speech)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> Unit
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> say(R.string.search_voice_mic_permission)
                else -> say(R.string.search_voice_failed)
            }
        }

        override fun onResults(results: Bundle?) {
            val words = voiceSearchWords(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), heard)
            rest("result ${words.split(' ').count { it.isNotBlank() }} words")
            deliver(words)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf(String::isNotBlank)?.let {
                heard = it
                attempt.partial()
            }
        }
    }
}

/** Null on a TV without speech recognition. */
@Composable
internal fun rememberSearchVoice(onWords: (String) -> Unit): SearchVoice? {
    val context = LocalContext.current
    val recognizer = remember(context) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) null else runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
    } ?: return null
    val voice = remember(recognizer) { SearchVoice(context, recognizer) }
    val latestOnWords by rememberUpdatedState(onWords)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { voice.permission(it) }
    DisposableEffect(voice) {
        voice.onWords = { latestOnWords(it) }
        voice.askPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) }
        recognizer.setRecognitionListener(voice.listener)
        onDispose {
            recognizer.setRecognitionListener(null)
            recognizer.destroy()
        }
    }
    return voice
}
