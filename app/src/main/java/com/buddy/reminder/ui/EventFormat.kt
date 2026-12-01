package com.buddy.reminder.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.buddy.reminder.alarm.AlarmScheduler
import com.buddy.reminder.data.EventCategory
import com.buddy.reminder.data.ReminderEvent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text / date helpers shared by the screens. */
object EventFormat {

    private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val NOTE_DATE = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH)
    private val DAY_ONLY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

    private fun zone(): ZoneId = ZoneId.systemDefault()

    fun time(ms: Long): String = TIME.format(Instant.ofEpochMilli(ms).atZone(zone()))

    fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate()

    /** Minutes between the alert and the event itself (0 for notes / alerts at event time). */
    fun bufferMinutes(e: ReminderEvent): Int =
        if (!e.hasAlarm) 0 else Math.round((e.eventTimestamp - e.alarmTimestamp) / 60_000.0).toInt().coerceAtLeast(0)

    /** "3h", "15m", "1h 30m": used inside the card pill. */
    fun compactBuffer(min: Int): String {
        val h = min / 60
        val m = min % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    /** Remaining time: "22s", "14m 22s", "2h 5m", "1d 3h". */
    fun countdown(remainingMs: Long): String {
        val total = (remainingMs.coerceAtLeast(0L) + 999) / 1000     // round up so it never shows 0s early
        val d = total / 86_400
        val h = (total % 86_400) / 3_600
        val m = (total % 3_600) / 60
        val sec = total % 60
        return when {
            d > 0 -> "${d}d ${h}h"
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${sec}s"
            else -> "${sec}s"
        }
    }

    /** "3 hrs", "1 hr", "45 mins", "1 min": used in the Settings rule pills. */
    fun longBuffer(min: Int): String {
        if (min <= 0) return "At event time"
        if (min % 60 == 0) {
            val h = min / 60
            return "$h ${if (h == 1) "hr" else "hrs"}"
        }
        return "$min ${if (min == 1) "min" else "mins"}"
    }

    fun subtitle(e: ReminderEvent): String {
        val first = if (e.hasAlarm) time(e.eventTimestamp)
        else "Note · " + NOTE_DATE.format(Instant.ofEpochMilli(e.createdAt).atZone(zone()))
        return if (e.details.isNotBlank()) "$first • ${e.details}" else first
    }

    /** "Alert 3h early (3:00 PM)", or null for plain notes. */
    fun alertText(e: ReminderEvent): String? {
        if (!e.hasAlarm) return null
        val m = bufferMinutes(e)
        return if (m > 0) "Alert ${compactBuffer(m)} early (${time(e.alarmTimestamp)})"
        else "Alert at ${time(e.alarmTimestamp)}"
    }

    fun icon(c: EventCategory): ImageVector = when (c) {
        EventCategory.FLIGHT -> Icons.Filled.Flight
        EventCategory.CONCERT -> Icons.Filled.MusicNote
        EventCategory.TRAIN_BUS -> Icons.Filled.Train
        EventCategory.MOVIE -> Icons.Filled.Movie
        EventCategory.MEETING -> Icons.Filled.Videocam
        EventCategory.GENERAL -> Icons.Filled.Description
    }

    /** Name used on the Settings tab (matches the Figma labels). */
    fun ruleLabel(c: EventCategory): String = when (c) {
        EventCategory.FLIGHT -> "Flight Ticket"
        EventCategory.CONCERT -> "Concert / Event"
        EventCategory.TRAIN_BUS -> "Train / Bus"
        EventCategory.MOVIE -> "Movie Ticket"
        EventCategory.MEETING -> "Google Meet"
        EventCategory.GENERAL -> "General Note"
    }

    /** "TODAY • NOV 29", "TOMORROW • NOV 30", "DEC 2". */
    fun dayHeading(date: LocalDate, today: LocalDate): String {
        val d = DAY_ONLY.format(date).uppercase(Locale.ENGLISH)
        return when (date) {
            today -> "TODAY • $d"
            today.plusDays(1) -> "TOMORROW • $d"
            else -> d
        }
    }
}

/** Runtime permission snapshot used to show the prompts only when something is missing. */
data class PermissionState(val mic: Boolean, val notifications: Boolean, val exactAlarms: Boolean) {
    val allGranted: Boolean get() = mic && notifications && exactAlarms

    companion object {
        fun read(ctx: Context): PermissionState {
            val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val notif = if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(ctx).areNotificationsEnabled()
            }
            return PermissionState(mic, notif, AlarmScheduler.canScheduleExact(ctx))
        }
    }
}
