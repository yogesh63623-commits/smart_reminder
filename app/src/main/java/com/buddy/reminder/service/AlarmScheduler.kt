package com.buddy.reminder.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.buddy.reminder.data.ReminderEvent

object AlarmScheduler {

    const val ACTION_ALARM = "com.buddy.reminder.action.REMINDER_ALARM"
    const val EXTRA_ID = "event_id"
    const val EXTRA_TITLE = "event_title"
    const val EXTRA_CATEGORY = "event_category"
    const val EXTRA_PRIORITY = "event_priority"
    const val EXTRA_EVENT_TS = "event_ts"
    const val EXTRA_DETAILS = "event_details"

    /**
     * Schedules an exact, Doze-safe alarm at alarmTimestamp.
     * Returns true if it was exact; false if exact-alarm permission is missing
     * (API 31+) and an inexact-but-still-Doze-safe alarm was used instead.
     */
    fun schedule(context: Context, event: ReminderEvent): Boolean {
        if (!event.hasAlarm || event.isDone) return false
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        val pi = pendingIntent(context, event)

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        return try {
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.alarmTimestamp, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.alarmTimestamp, pi)
            }
            canExact
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.alarmTimestamp, pi)
            false
        }
    }

    fun cancel(context: Context, eventId: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM)
        val pi = PendingIntent.getBroadcast(
            context, eventId.toInt(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    /** True when exact alarms are allowed (Settings tab can deep-link if false). */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }

    private fun pendingIntent(context: Context, e: ReminderEvent): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(ACTION_ALARM)
            .putExtra(EXTRA_ID, e.id)
            .putExtra(EXTRA_TITLE, e.title)
            .putExtra(EXTRA_CATEGORY, e.category)
            .putExtra(EXTRA_PRIORITY, e.priority)
            .putExtra(EXTRA_EVENT_TS, e.eventTimestamp)
            .putExtra(EXTRA_DETAILS, e.details)
        return PendingIntent.getBroadcast(
            context, e.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
