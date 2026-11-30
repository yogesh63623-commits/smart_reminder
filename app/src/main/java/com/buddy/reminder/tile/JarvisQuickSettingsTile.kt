package com.buddy.reminder.tile

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.buddy.reminder.MainActivity
import com.buddy.reminder.voice.VoiceInputActivity

/**
 * Quick Settings tile. Tap -> check RECORD_AUDIO -> open the transparent [VoiceInputActivity].
 * If the microphone permission is missing, the app opens once so the user can grant it.
 * Nothing runs in the background.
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
        // On the lock screen, ask for unlock first, then continue.
        if (isLocked) unlockAndRun { launchFlow() } else launchFlow()
    }

    private fun launchFlow() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            startVoiceInputActivity()
        } else {
            open(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
            )
        }
    }

    private fun startVoiceInputActivity() = open(Intent(this, VoiceInputActivity::class.java))

    private fun open(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14 replaced the Intent overload with a PendingIntent one.
            val pi = PendingIntent.getActivity(
                this, intent.component.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
