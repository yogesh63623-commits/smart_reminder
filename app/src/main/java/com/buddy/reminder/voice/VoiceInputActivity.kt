package com.buddy.reminder.voice

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.buddy.reminder.notification.ReminderNotifier
import com.buddy.reminder.parser.CommandProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Transparent bridge activity: ready tone -> system voice dialog -> CommandProcessor ->
 * heads-up notification + spoken confirmation -> finish. No UI of its own.
 */
class VoiceInputActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var tone: ToneGenerator? = null
    private var finishing = false

    private val speechLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val heard = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (result.resultCode == RESULT_OK && heard.isNotEmpty()) process(heard) else finishNow()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)        // warm up while the user is speaking
        playReadyTone()
        // Let the tone play before the voice dialog grabs the microphone.
        handler.postDelayed({ launchRecognizer() }, 250)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        tone?.release()
        tone = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------

    private fun playReadyTone() {
        try {
            tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).also {
                it.startTone(ToneGenerator.TONE_PROP_ACK, 150)
            }
        } catch (_: RuntimeException) {
            // No audio output available; carry on silently.
        }
    }

    private fun launchRecognizer() {
        if (isFinishing || isDestroyed) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Tell Jarvis what to remember")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No voice input app found on this phone", Toast.LENGTH_LONG).show()
            finishNow()
        }
    }

    private fun process(transcript: String) {
        lifecycleScope.launch {
            val reply = try {
                val result = CommandProcessor(applicationContext).processDetailed(transcript)
                ReminderNotifier.show(applicationContext, result.event)
                result.reply
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Sorry, something went wrong while saving that."
            }
            speak(reply)
        }
    }

    // ------------------------------------------------------------------
    // Text-to-speech
    // ------------------------------------------------------------------

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            // No speech engine: the heads-up notification is the confirmation.
            pendingSpeech?.let { finishNow() }
            return
        }
        if (engine.setLanguage(Locale.getDefault()).let {
                it == TextToSpeech.LANG_MISSING_DATA || it == TextToSpeech.LANG_NOT_SUPPORTED
            }
        ) engine.setLanguage(Locale.US)
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { handler.post { finishNow() } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { handler.post { finishNow() } }
            override fun onError(utteranceId: String?, errorCode: Int) { handler.post { finishNow() } }
        })
        ttsReady = true
        pendingSpeech?.let { pendingSpeech = null; speakNow(it) }
    }

    private fun speak(text: String) {
        if (ttsReady) speakNow(text) else pendingSpeech = text
        // Safety net so the invisible activity can never hang around.
        handler.postDelayed({ finishNow() }, 20_000L)
    }

    private fun speakNow(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_confirm")
    }

    private fun finishNow() {
        if (finishing) return
        finishing = true
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
