package com.buddy.reminder.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.buddy.reminder.MainActivity
import com.buddy.reminder.data.ReminderEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Builds the short-lived heads-up notification shown right after a voice command is saved. */
object ReminderNotifier {

    const val CHANNEL_ID = "jarvis_headsup"
    private const val ID_OFFSET = 1_000_000          // keeps clear of AlarmReceiver's notification ids
    private const val AUTO_DISMISS_MS = 8_000L

    private val TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val DAY_FMT = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Jarvis confirmations", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Brief heads-up summary after you add a reminder by voice"
                enableVibration(true)
            }
        )
    }

    /** One-line summary, e.g. "⏰ Call mom · in 10 mins" or "📝 Buy milk". */
    fun summaryFor(event: ReminderEvent, now: Long = System.currentTimeMillis()): String {
        if (!event.hasAlarm) return "📝 ${event.title}"
        return "⏰ ${event.title} · ${relativeTime(event.eventTimestamp, now)}"
    }

    /** Shows the heads-up notification. Silently does nothing if notifications are not allowed. */
    @SuppressLint("MissingPermission")
    fun show(context: Context, event: ReminderEvent) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(app)

        val zone = ZoneId.systemDefault()
        val body = buildString {
            if (event.hasAlarm) {
                append("Alert at ")
                append(TIME_FMT.format(Instant.ofEpochMilli(event.alarmTimestamp).atZone(zone)))
            } else {
                append("Saved as a note")
            }
            if (event.details.isNotBlank()) append(" · ").append(event.details)
        }

        val openApp = PendingIntent.getActivity(
            app, event.id.toInt(),
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(summaryFor(event))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)       // heads-up on Android 7 and below
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setTimeoutAfter(AUTO_DISMISS_MS)
            .setContentIntent(openApp)
            .build()

        try {
            NotificationManagerCompat.from(app).notify(ID_OFFSET + event.id.toInt(), notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    private fun relativeTime(targetMs: Long, nowMs: Long): String {
        val mins = Math.round((targetMs - nowMs) / 60_000.0).toInt()
        return when {
            mins <= 0 -> "now"
            mins < 60 -> "in $mins min${if (mins == 1) "" else "s"}"
            mins < 24 * 60 -> {
                val h = mins / 60
                val m = mins % 60
                "in $h hr${if (h == 1) "" else "s"}" + if (m > 0) " $m min${if (m == 1) "" else "s"}" else ""
            }
            else -> {
                val at = Instant.ofEpochMilli(targetMs).atZone(ZoneId.systemDefault())
                "${DAY_FMT.format(at)} at ${TIME_FMT.format(at)}"
            }
        }
    }
}
