package com.buddy.reminder.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.ReminderEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Everything the ringing service, the alarm screen and the notification buttons need. */
data class RingData(
    val id: Long,
    val title: String,
    val line: String,
    val fireTs: Long,
    val category: String,
    val priority: String,
    val eventTs: Long,
    val details: String
) {
    fun putInto(i: Intent): Intent = i
        .putExtra(AlarmScheduler.EXTRA_ID, id)
        .putExtra(AlarmScheduler.EXTRA_TITLE, title)
        .putExtra(AlarmRingService.EXTRA_LINE, line)
        .putExtra(AlarmRingService.EXTRA_FIRE_TS, fireTs)
        .putExtra(AlarmScheduler.EXTRA_CATEGORY, category)
        .putExtra(AlarmScheduler.EXTRA_PRIORITY, priority)
        .putExtra(AlarmScheduler.EXTRA_EVENT_TS, eventTs)
        .putExtra(AlarmScheduler.EXTRA_DETAILS, details)

    companion object {
        fun from(i: Intent?): RingData = RingData(
            id = i?.getLongExtra(AlarmScheduler.EXTRA_ID, 0L) ?: 0L,
            title = i?.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder",
            line = i?.getStringExtra(AlarmRingService.EXTRA_LINE).orEmpty(),
            fireTs = i?.getLongExtra(AlarmRingService.EXTRA_FIRE_TS, System.currentTimeMillis())
                ?: System.currentTimeMillis(),
            category = i?.getStringExtra(AlarmScheduler.EXTRA_CATEGORY) ?: "GENERAL",
            priority = i?.getStringExtra(AlarmScheduler.EXTRA_PRIORITY) ?: "STANDARD",
            eventTs = i?.getLongExtra(AlarmScheduler.EXTRA_EVENT_TS, 0L) ?: 0L,
            details = i?.getStringExtra(AlarmScheduler.EXTRA_DETAILS).orEmpty()
        )
    }
}

/**
 * Rings like an alarm clock: loops the phone's alarm sound plus vibration until Stop, Snooze,
 * or [MAX_RING_MS]. The full-screen notification opens [AlarmRingActivity] over the lock screen.
 */
class AlarmRingService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ring = RingData.from(intent)
        when (intent?.action) {
            ACTION_DISMISS -> { stopRinging(ring.id.toInt()); return START_NOT_STICKY }
            ACTION_SNOOZE -> { snooze(ring); return START_NOT_STICKY }
        }

        val notifId = ring.id.toInt()
        val notification = buildNotification(this, ring, ongoing = true)
        mutableRinging.value = true            // before the notification, so the alarm screen stays open
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(notifId, notification)
            }
        } catch (e: Exception) {
            // Foreground start refused: still show the alert.
            getSystemService(NotificationManager::class.java).notify(notifId, notification)
        }
        acquireWakeLock()
        startSound()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopRinging(notifId) }, MAX_RING_MS)
        return START_NOT_STICKY
    }

    private fun snooze(ring: RingData) {
        val at = System.currentTimeMillis() + SNOOZE_MINS * 60_000L
        AlarmScheduler.schedule(
            this,
            ReminderEvent(
                id = ring.id, title = ring.title, category = ring.category, priority = ring.priority,
                eventTimestamp = ring.eventTs, alarmTimestamp = at, details = ring.details
            )
        )
        // Keep the saved reminder in step with the new alert time (Home / Schedule show it).
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.get(app).reminderDao()
                dao.getById(ring.id)?.let { dao.update(it.copy(alarmTimestamp = at, isDone = false)) }
            } catch (_: Exception) { }
        }
        stopRinging(ring.id.toInt())
    }

    private var wakeLock: PowerManager.WakeLock? = null

    private fun acquireWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
            wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:alarm")
                .apply { acquire(MAX_RING_MS + 5_000L) }
        } catch (_: Exception) { }
    }

    private fun releaseWakeLock() {
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
        wakeLock = null
    }

    private fun startSound() {
        stopSound()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
            player?.release()
            player = null
        }
        @Suppress("DEPRECATION")
        vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        val pattern = longArrayOf(0, 700, 500)
        try {
            if (Build.VERSION.SDK_INT >= 26) vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            else @Suppress("DEPRECATION") vibrator?.vibrate(pattern, 0)
        } catch (_: Exception) { }
    }

    private fun stopSound() {
        try { player?.stop() } catch (_: Exception) { }
        player?.release()
        player = null
        try { vibrator?.cancel() } catch (_: Exception) { }
    }

    private fun stopRinging(notifId: Int) {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        releaseWakeLock()
        mutableRinging.value = false
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
        getSystemService(NotificationManager::class.java).cancel(notifId)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        releaseWakeLock()
        mutableRinging.value = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_DISMISS = "com.buddy.reminder.ACTION_STOP_ALARM"
        const val ACTION_SNOOZE = "com.buddy.reminder.ACTION_SNOOZE_ALARM"
        const val EXTRA_LINE = "extra_line"
        const val EXTRA_FIRE_TS = "extra_fire_ts"
        const val CHANNEL_ID = "jarvis_alarm"
        const val SNOOZE_MINS = 15
        private const val MAX_RING_MS = 60_000L

        private val mutableRinging = MutableStateFlow(false)
        /** True while the alarm is sounding; the alarm screen closes itself when this turns false. */
        val ringing: StateFlow<Boolean> = mutableRinging

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Rings when a reminder is due"
                    setSound(null, null)          // the service plays the looping sound itself
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }

        private fun serviceAction(ctx: Context, ring: RingData, action: String): PendingIntent =
            PendingIntent.getService(
                ctx, ring.id.toInt(),
                ring.putInto(Intent(ctx, AlarmRingService::class.java)).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        fun buildNotification(ctx: Context, ring: RingData, ongoing: Boolean): Notification {
            val channel = if (ongoing) { ensureChannel(ctx); CHANNEL_ID }
            else { AlarmReceiver.ensureLoudChannel(ctx); AlarmReceiver.LOUD_CHANNEL_ID }
            val screen = PendingIntent.getActivity(
                ctx, ring.id.toInt(),
                ring.putInto(Intent(ctx, AlarmRingActivity::class.java))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val text = ring.line.ifBlank { "Reminder" }
            return NotificationCompat.Builder(ctx, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(ring.title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(ongoing)
                .setAutoCancel(false)
                .setContentIntent(screen)
                .setFullScreenIntent(screen, true)
                .addAction(0, "Remind in $SNOOZE_MINS min", serviceAction(ctx, ring, ACTION_SNOOZE))
                .addAction(0, "Stop", serviceAction(ctx, ring, ACTION_DISMISS))
                .setDeleteIntent(serviceAction(ctx, ring, ACTION_DISMISS))
                .build()
        }
    }
}
