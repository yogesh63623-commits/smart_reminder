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
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Short-lived heads-up banner shown right after a voice command is saved:
 *  - reminder -> "Reminder set at <alert time>"
 *  - note     -> "Noted"
 */
object ReminderNotifier {

    const val CHANNEL_ID = "jarvis_headsup"
    private const val ID_OFFSET = 1_000_000          // keeps clear of AlarmReceiver's notification ids
    private const val ERROR_ID = 999_999
    private const val AUTO_DISMISS_MS = 8_000L

    private val TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val DAY_TIME_FMT = DateTimeFormatter.ofPattern("EEE, d MMM 'at' h:mm a", Locale.ENGLISH)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Jarvis confirmations", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Brief banner after you add a reminder or note by voice"
                enableVibration(true)
            }
        )
    }

    /** Banner headline: "Reminder set at 3:00 PM" for reminders, "Noted" for notes. */
    fun headline(event: ReminderEvent): String =
        if (event.hasAlarm) "Reminder set at ${formatTime(event.alarmTimestamp)}" else "Noted"

    /** Second line: what it is and when the event itself happens. */
    fun detailLine(event: ReminderEvent): String = buildString {
        append(event.title)
        if (event.hasAlarm) {
            append(" · ")
            append(if (event.alarmTimestamp >= event.eventTimestamp) "at " else "event at ")
            append(formatTime(event.eventTimestamp))
        }
        if (event.details.isNotBlank()) append(" · ").append(event.details)
    }

    fun show(context: Context, event: ReminderEvent) =
        post(context, ID_OFFSET + event.id.toInt(), headline(event), detailLine(event), event.id.toInt())

    fun showError(context: Context) =
        post(context, ERROR_ID, "Couldn't save that", "Please try again.", ERROR_ID)

    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun post(context: Context, notificationId: Int, title: String, text: String, requestCode: Int) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel(app)

        val openApp = PendingIntent.getActivity(
            app, requestCode,
            Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)       // heads-up on Android 7 and below
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setTimeoutAfter(AUTO_DISMISS_MS)
            .setContentIntent(openApp)
            .build()

        try {
            NotificationManagerCompat.from(app).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    /** "3:00 PM" for today, "Tue, 1 Dec at 3:00 PM" for any other day. */
    private fun formatTime(millis: Long): String {
        val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return if (at.toLocalDate() == LocalDate.now(at.zone)) TIME_FMT.format(at) else DAY_TIME_FMT.format(at)
    }
}
