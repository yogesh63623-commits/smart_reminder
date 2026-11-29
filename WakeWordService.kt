package com.buddy.reminder.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.buddy.reminder.parser.CommandProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

enum class AssistantState { IDLE, WAKE_LISTENING, ACKNOWLEDGING, LISTENING, PROCESSING, SPEAKING }

/**
 * Siri-style loop:
 *   listen for "Hey Jarvis" -> speak "Yes? How can I help?" -> capture command
 *   -> CommandProcessor (parse, save, schedule) -> speak confirmation -> back to wake listening.
 *
 * Wake detection uses SpeechRecognizer in a restart loop (no extra SDK needed).
 * Start this service from the UI (mic permission granted, app in foreground);
 * Android 14 blocks starting microphone foreground services from the background.
 */
class WakeWordService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_START = "com.buddy.reminder.action.START_WAKE"
        const val ACTION_STOP = "com.buddy.reminder.action.STOP_WAKE"
        const val ACTION_MANUAL = "com.buddy.reminder.action.MANUAL_TRIGGER"

        private const val CHANNEL_ID = "jarvis_listening"
        private const val NOTIF_ID = 1001
        private const val UTT_ACK = "jarvis_ack"
        private const val UTT_REPLY = "jarvis_reply"
        private const val COMMAND_TIMEOUT_MS = 12_000L

        private val WAKE_REGEX = Regex(
            """\b(?:(?:hey|hay|hi|okay|ok)\s+)?(?:jarvis|jervis|jarvas|jarves)\b""",
            RegexOption.IGNORE_CASE
        )

        private val _state = MutableStateFlow(AssistantState.IDLE)
        val state: StateFlow<AssistantState> = _state.asStateFlow()

        private val _lastTranscript = MutableStateFlow("")
        val lastTranscript: StateFlow<String> = _lastTranscript.asStateFlow()

        private val _lastReply = MutableStateFlow("")
        val lastReply: StateFlow<String> = _lastReply.asStateFlow()

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        /** Begin always-on "Hey Jarvis" listening. Returns false if mic permission is missing. */
        fun start(context: Context): Boolean = launch(context, ACTION_START)

        /** Mic FAB: skip the wake word and go straight to "Yes? How can I help?". */
        fun triggerManually(context: Context): Boolean = launch(context, ACTION_MANUAL)

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        private fun launch(context: Context, action: String): Boolean {
            if (!hasMicPermission(context)) return false
            ContextCompat.startForegroundService(
                context, Intent(context, WakeWordService::class.java).setAction(action)
            )
            return true
        }
    }

    private enum class Mode { WAKE, COMMAND }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val processor by lazy { CommandProcessor(applicationContext) }

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsFailed = false
    private var pendingSpeech: Pair<String, String>? = null

    private val restartWake = Runnable {
        if (_state.value == AssistantState.WAKE_LISTENING) startRecognizer(Mode.WAKE)
    }
    private val commandTimeout = Runnable {
        if (_state.value == AssistantState.LISTENING) {
            stopRecognizer()
            resumeWake(300)
        }
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    override fun onCreate() {
        super.onCreate()
        createChannel()
        tts = TextToSpeech(this, this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasMicPermission(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            goForeground()
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_MANUAL -> beginManual()
            else -> if (_state.value == AssistantState.IDLE) resumeWake(0)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        stopRecognizer()
        tts?.stop()
        tts?.shutdown()
        tts = null
        _state.value = AssistantState.IDLE
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Text-to-speech
    // ------------------------------------------------------------------

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            ttsFailed = true
            pendingSpeech?.let { (_, id) -> pendingSpeech = null; onSpeechDone(id) }
            return
        }
        val result = engine.setLanguage(Locale.getDefault())
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                handler.post { onSpeechDone(utteranceId.orEmpty()) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handler.post { onSpeechDone(utteranceId.orEmpty()) }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                handler.post { onSpeechDone(utteranceId.orEmpty()) }
            }
        })
        ttsReady = true
        pendingSpeech?.let { (text, id) -> pendingSpeech = null; speak(text, id) }
    }

    private fun speak(text: String, id: String) {
        _state.value = if (id == UTT_ACK) AssistantState.ACKNOWLEDGING else AssistantState.SPEAKING
        if (!ttsReady) {
            if (ttsFailed) onSpeechDone(id) else pendingSpeech = text to id
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    private fun onSpeechDone(id: String) {
        when (id) {
            UTT_ACK -> startCommandListening()
            UTT_REPLY -> resumeWake(600)
        }
    }

    // ------------------------------------------------------------------
    // Conversation flow
    // ------------------------------------------------------------------

    private fun resumeWake(delayMs: Long) {
        _state.value = AssistantState.WAKE_LISTENING
        handler.removeCallbacks(restartWake)
        handler.postDelayed(restartWake, delayMs)
    }

    private fun beginManual() {
        val s = _state.value
        if (s == AssistantState.PROCESSING || s == AssistantState.SPEAKING ||
            s == AssistantState.ACKNOWLEDGING || s == AssistantState.LISTENING
        ) return
        handler.removeCallbacksAndMessages(null)
        stopRecognizer()
        acknowledge()
    }

    private fun acknowledge() {
        speak("Yes? How can I help?", UTT_ACK)
    }

    private fun onWakeDetected(fullText: String) {
        if (_state.value != AssistantState.WAKE_LISTENING) return
        handler.removeCallbacks(restartWake)
        stopRecognizer()

        val match = WAKE_REGEX.find(fullText)
        val inline = match?.let { fullText.substring(it.range.last + 1) }.orEmpty()
            .trim(' ', ',', '.', '!')

        if (inline.split(Regex("""\s+""")).size >= 2) {
            handleCommand(inline)      // "Hey Jarvis, remind me about ..." in one breath
        } else {
            acknowledge()
        }
    }

    private fun startCommandListening() {
        _state.value = AssistantState.LISTENING
        startRecognizer(Mode.COMMAND)
        handler.removeCallbacks(commandTimeout)
        handler.postDelayed(commandTimeout, COMMAND_TIMEOUT_MS)
    }

    private fun handleCommand(rawText: String) {
        handler.removeCallbacks(commandTimeout)
        stopRecognizer()
        val text = WAKE_REGEX.replace(rawText, " ").trim()
        if (text.isBlank()) {
            speak("Sorry, I didn't catch that.", UTT_REPLY)
            return
        }
        _state.value = AssistantState.PROCESSING
        _lastTranscript.value = text
        scope.launch {
            val reply = try {
                processor.process(text)
            } catch (e: Exception) {
                "Sorry, something went wrong while saving that."
            }
            _lastReply.value = reply
            speak(reply, UTT_REPLY)
        }
    }

    // ------------------------------------------------------------------
    // SpeechRecognizer
    // ------------------------------------------------------------------

    private fun startRecognizer(mode: Mode) {
        stopRecognizer()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopSelf()
            return
        }
        val rec = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = rec

        rec.setRecognitionListener(object : RecognitionListener {
            private fun alive() = recognizer === rec

            override fun onPartialResults(partialResults: Bundle?) {
                if (!alive() || mode != Mode.WAKE) return
                val text = firstResult(partialResults) ?: return
                val m = WAKE_REGEX.find(text) ?: return
                // Only act early if the user paused right after the wake phrase;
                // otherwise wait for the final result so we get the full sentence.
                val after = text.substring(m.range.last + 1).trim(' ', ',', '.', '!')
                if (after.isEmpty()) onWakeDetected(text)
            }

            override fun onResults(results: Bundle?) {
                if (!alive()) return
                val text = firstResult(results).orEmpty()
                if (mode == Mode.WAKE) {
                    if (WAKE_REGEX.containsMatchIn(text)) onWakeDetected(text)
                    else if (_state.value == AssistantState.WAKE_LISTENING) resumeWake(250)
                } else {
                    handleCommand(text)
                }
            }

            override fun onError(error: Int) {
                if (!alive()) return
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    stopSelf()
                    return
                }
                if (mode == Mode.WAKE) {
                    val delay = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 250L
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1_500L
                        else -> 1_000L
                    }
                    if (_state.value == AssistantState.WAKE_LISTENING) resumeWake(delay)
                } else {
                    handler.removeCallbacks(commandTimeout)
                    stopRecognizer()
                    speak("Sorry, I didn't catch that.", UTT_REPLY)
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            if (mode == Mode.WAKE) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            } else {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_500L)
            }
        }
        rec.startListening(intent)
    }

    private fun stopRecognizer() {
        val rec = recognizer ?: return
        recognizer = null            // listener callbacks now ignore themselves
        try { rec.cancel() } catch (_: Exception) { }
        try { rec.destroy() } catch (_: Exception) { }
    }

    private fun firstResult(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    // ------------------------------------------------------------------
    // Foreground notification
    // ------------------------------------------------------------------

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Jarvis listening", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val openPi = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 1, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Jarvis is listening")
            .setContentText("Say \"Hey Jarvis\" to add a note or reminder")
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Stop", stopPi)
            .apply { if (openPi != null) setContentIntent(openPi) }
            .build()
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }
}
