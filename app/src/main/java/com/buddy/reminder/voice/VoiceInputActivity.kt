package com.buddy.reminder.voice

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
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
 * Transparent bridge activity: pop sound -> system voice dialog -> CommandProcessor ->
 * heads-up banner ("Reminder set at ..." / "Noted") -> finish. No UI and no spoken reply.
 */
class VoiceInputActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null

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
        playPop()
        // Short gap so the pop is heard before the voice dialog takes the microphone.
        handler.postDelayed({ launchRecognizer() }, 200)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        tone?.release()
        tone = null
        super.onDestroy()
    }

    private fun playPop() {
        try {
            tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90).also {
                it.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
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
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a reminder or a note")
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
            try {
                val result = CommandProcessor(applicationContext).processDetailed(transcript)
                ReminderNotifier.show(applicationContext, result.event)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ReminderNotifier.showError(applicationContext)
            }
            finishNow()
        }
    }

    private fun finishNow() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
