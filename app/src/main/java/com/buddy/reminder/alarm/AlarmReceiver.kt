package com.buddy.reminder.alarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.EventCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Fires when an exact alarm goes off: starts [AlarmRingService] (looping sound + full-screen alarm
 * screen). Also re-arms all pending alarms after reboot / exact-alarm permission changes.
 */
class AlarmReceiver : BroadcastReceiver() {

    companion object {
        /** Used only when the ringing service cannot start: a loud alarm-stream notification. */
        const val LOUD_CHANNEL_ID = "jarvis_alarm_loud"

        fun ensureLoudChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(LOUD_CHANNEL_ID) != null) return
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(LOUD_CHANNEL_ID, "Alarm (backup)", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Rings when a reminder is due"
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 700, 500, 700, 500)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                }
            )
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

    private fun handleAlarm(context: Context, intent: Intent) {
        val app = context.applicationContext
        val categoryName = intent.getStringExtra(AlarmScheduler.EXTRA_CATEGORY) ?: EventCategory.GENERAL.name
        val eventTs = intent.getLongExtra(AlarmScheduler.EXTRA_EVENT_TS, 0L)
        val details = intent.getStringExtra(AlarmScheduler.EXTRA_DETAILS).orEmpty()
        val label = EventCategory.labelFor(categoryName)

        val timeText = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(eventTs).atZone(ZoneId.systemDefault()))
        val line = buildString {
            append(if (eventTs > 0) "$label at $timeText" else label)
            if (details.isNotBlank()) append(" · $details")
        }

        val ring = RingData(
            id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, 0L),
            title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder",
            line = line,
            fireTs = System.currentTimeMillis(),
            category = categoryName,
            priority = intent.getStringExtra(AlarmScheduler.EXTRA_PRIORITY) ?: "STANDARD",
            eventTs = eventTs,
            details = details
        )

        try {
            ContextCompat.startForegroundService(app, ring.putInto(Intent(app, AlarmRingService::class.java)))
        } catch (e: Exception) {
            // Service start refused: fall back to a loud full-screen notification (no looping sound).
            ensureLoudChannel(app)
            try {
                NotificationManagerCompat.from(app)
                    .notify(ring.id.toInt(), AlarmRingService.buildNotification(app, ring, ongoing = false))
            } catch (_: SecurityException) { }
        }
    }
}
