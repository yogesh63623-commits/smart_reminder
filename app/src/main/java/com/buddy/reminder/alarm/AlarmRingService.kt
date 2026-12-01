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
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.buddy.reminder.MainActivity

/**
 * Rings like an alarm clock: loops the phone's alarm sound (plus vibration) until the user taps
 * Dismiss, opens the notification, or [MAX_RING_MS] passes. No spoken text.
 */
class AlarmRingService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            stopRinging()
            return START_NOT_STICKY
        }
        val id = intent?.getLongExtra(AlarmScheduler.EXTRA_ID, 0L) ?: 0L
        val title = intent?.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "Reminder"
        val line = intent?.getStringExtra(EXTRA_LINE).orEmpty()
        val notifId = id.toInt()

        val notification = buildNotification(this, notifId, title, line, ongoing = true)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(notifId, notification)
            }
        } catch (e: Exception) {
            // Foreground start refused: still show the alert; sound plays only while the process lives.
            getSystemService(NotificationManager::class.java).notify(notifId, notification)
        }
        activeId = notifId
        startSound()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopRinging() }, MAX_RING_MS)
        return START_NOT_STICKY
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

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
        getSystemService(NotificationManager::class.java).cancel(activeId)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        super.onDestroy()
    }

    companion object {
        const val ACTION_DISMISS = "com.buddy.reminder.ACTION_DISMISS_ALARM"
        const val EXTRA_LINE = "extra_line"
        const val CHANNEL_ID = "jarvis_alarm"
        private const val MAX_RING_MS = 60_000L
        private var activeId = 0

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

        fun dismissIntent(context: Context, notifId: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, notifId,
                Intent(context, AlarmReceiver::class.java).setAction(ACTION_DISMISS)
                    .putExtra(AlarmScheduler.EXTRA_ID, notifId.toLong()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        fun buildNotification(ctx: Context, notifId: Int, title: String, line: String, ongoing: Boolean): Notification {
            ensureChannel(ctx)
            val open = PendingIntent.getActivity(
                ctx, notifId,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(line.ifBlank { "Reminder" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(line.ifBlank { "Reminder" }))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(ongoing)
                .setAutoCancel(false)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .addAction(0, "Dismiss", dismissIntent(ctx, notifId))
                .setDeleteIntent(dismissIntent(ctx, notifId))
                .build()
        }
    }
}
