package com.buddy.reminder.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.buddy.reminder.data.BufferSettings

/**
 * Android 11+ will not give a microphone foreground service any audio when it is started from
 * the background, and Android 14+ forbids starting one from BOOT_COMPLETED at all.
 * So after a reboot (or if the system killed the service) we post a "tap to resume" notification;
 * tapping it opens the app, and the app starts WakeWordService while it is in the foreground.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "jarvis_restart"
        const val EXTRA_START_JARVIS = "start_jarvis"
        private const val NOTIF_ID = 7001

        fun postRestartPrompt(context: Context) {
            val app = context.applicationContext
            val nm = app.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Resume Jarvis", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
                putExtra(EXTRA_START_JARVIS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            } ?: return
            val pi = PendingIntent.getActivity(
                app, 7, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Tap to wake Jarvis")
                .setContentText("Android needs the app opened once to resume \"Hey Jarvis\" listening.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID, notification)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED &&
            BufferSettings(context).wakeServiceActive
        ) {
            postRestartPrompt(context)
        }
    }
}
