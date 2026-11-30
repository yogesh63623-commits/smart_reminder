package com.buddy.reminder.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.buddy.reminder.voice.VoiceInputActivity

/**
 * Quick Settings tile. Tapping it collapses the panel and opens the transparent
 * [VoiceInputActivity], which shows the system voice dialog. Nothing runs in the background.
 *
 * Note: the system speech dialog uses the speech app's own microphone permission, so this app
 * does not need RECORD_AUDIO to start it; the tile therefore does not gate on that permission.
 */
class JarvisQuickSettingsTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Jarvis"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // On the lock screen, ask for unlock first, then open the voice dialog.
        if (isLocked) unlockAndRun { startVoiceInputActivity() } else startVoiceInputActivity()
    }

    private fun startVoiceInputActivity() {
        val intent = Intent(this, VoiceInputActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14 replaced the Intent overload with a PendingIntent one.
            val pi = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
