package com.buddy.reminder.alarm

import android.app.AlarmManager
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
 * Fires when an exact alarm goes off: looping alarm sound with a Dismiss action (see AlarmRingService).
 * Also re-arms all pending alarms after reboot / exact-alarm permission changes.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AlarmScheduler.ACTION_ALARM -> handleAlarm(context, intent)
            AlarmRingService.ACTION_DISMISS -> context.startService(
                Intent(context, AlarmRingService::class.java).setAction(AlarmRingService.ACTION_DISMISS)
            )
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
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, 0L)
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder"
        val category = EventCategory.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_CATEGORY))
        val eventTs = intent.getLongExtra(AlarmScheduler.EXTRA_EVENT_TS, 0L)
        val details = intent.getStringExtra(AlarmScheduler.EXTRA_DETAILS).orEmpty()

        val timeText = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
            .format(Instant.ofEpochMilli(eventTs).atZone(ZoneId.systemDefault()))
        val line = buildString {
            append(if (eventTs > 0) "${category.label} at $timeText" else category.label)
            if (details.isNotBlank()) append(" · $details")
        }

        val ring = Intent(app, AlarmRingService::class.java)
            .putExtra(AlarmScheduler.EXTRA_ID, id)
            .putExtra(AlarmScheduler.EXTRA_TITLE, title)
            .putExtra(AlarmRingService.EXTRA_LINE, line)
        try {
            ContextCompat.startForegroundService(app, ring)
        } catch (e: Exception) {
            // Service start refused: fall back to a loud, non-looping heads-up notification.
            AlarmRingService.ensureChannel(app)
            try {
                NotificationManagerCompat.from(app).notify(
                    id.toInt(), AlarmRingService.buildNotification(app, id.toInt(), title, line, ongoing = false)
                )
            } catch (_: SecurityException) { }
        }
    }
}
