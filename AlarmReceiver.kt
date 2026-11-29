package com.buddy.reminder.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.BufferSettings
import com.buddy.reminder.data.EventCategory
import com.buddy.reminder.data.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fires when an exact alarm goes off: high-priority notification + optional spoken alert.
 * Also re-arms all pending alarms after reboot / exact-alarm permission changes.
 */
class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "jarvis_reminders"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Priority reminder alerts"
                enableVibration(true)
                setBypassDnd(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AlarmScheduler.ACTION_ALARM -> handleAlarm(context, intent)
            Intent.ACTION_BOOT_COMPLETED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> rescheduleAll(context)
        }
    }

    private fun rescheduleAll(context: Context) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(app).reminderDao()
                dao.getPendingAlarms(System.currentTimeMillis())
                    .forEach { AlarmScheduler.schedule(app, it) }
            } finally {
                pending.finish()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleAlarm(context: Context, intent: Intent) {
        val app = context.applicationContext
        ensureChannel(app)

        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, 0L)
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder"
        val category = EventCategory.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_CATEGORY))
        val priority = Priority.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_PRIORITY))
        val eventTs = intent.getLongExtra(AlarmScheduler.EXTRA_EVENT_TS, 0L)
        val details = intent.getStringExtra(AlarmScheduler.EXTRA_DETAILS).orEmpty()

        val timeText = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(eventTs).atZone(ZoneId.systemDefault()))

        val line = buildString {
            append(if (eventTs > 0) "${category.label} at $timeText" else category.label)
            if (details.isNotBlank()) append(" · $details")
        }

        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        val contentPi = launch?.let {
            PendingIntent.getActivity(
                app, id.toInt(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setPriority(
                if (priority == Priority.CRITICAL || priority == Priority.HIGH)
                    NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH
            )
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .apply { if (contentPi != null) setContentIntent(contentPi) }
            .build()

        try {
            NotificationManagerCompat.from(app).notify(id.toInt(), notification)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted; nothing else we can do here.
        }

        if (BufferSettings(app).voiceAlertsEnabled) {
            val spoken = buildString {
                append("Reminder: $title")
                if (eventTs > 0) append(" at $timeText")
                append(".")
                if (details.isNotBlank()) append(" $details.")
            }
            speak(app, goAsync(), spoken, id)
        }
    }

    private fun speak(app: Context, pending: PendingResult, text: String, id: Long) {
        val finished = AtomicBoolean(false)
        var tts: TextToSpeech? = null
        val handler = Handler(Looper.getMainLooper())

        fun finish() {
            if (finished.compareAndSet(false, true)) {
                try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
                pending.finish()
            }
        }
        // Safety net: a receiver must not hold the process forever.
        handler.postDelayed({ finish() }, 15_000L)

        tts = TextToSpeech(app) { status ->
            if (status != TextToSpeech.SUCCESS) {
                finish()
                return@TextToSpeech
            }
            val engine = tts ?: run { finish(); return@TextToSpeech }
            engine.language = Locale.getDefault()
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { handler.post { finish() } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { handler.post { finish() } }
                override fun onError(utteranceId: String?, errorCode: Int) { handler.post { finish() } }
            })
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alarm_$id")
        }
    }
}
