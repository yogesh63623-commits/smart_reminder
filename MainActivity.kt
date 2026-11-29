package com.buddy.reminder

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.buddy.reminder.overlay.OverlayPermissionHelper
import com.buddy.reminder.service.BootReceiver
import com.buddy.reminder.service.WakeWordService

/** Temporary launcher screen: permissions + start/stop Jarvis. The 3-tab Figma UI replaces this next. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Home() }
    }

    override fun onResume() {
        super.onResume()
        // Resume after reboot prompt, or restart if the user had it on.
        if (intent?.getBooleanExtra(BootReceiver.EXTRA_START_JARVIS, false) == true) {
            WakeWordService.start(this)
            intent?.removeExtra(BootReceiver.EXTRA_START_JARVIS)
        }
    }

    @Composable
    private fun Home() {
        val state by WakeWordService.state.collectAsState()
        val reply by WakeWordService.lastReply.collectAsState()

        val permLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { granted ->
            if (granted[Manifest.permission.RECORD_AUDIO] == true) {
                OverlayPermissionHelper.requestOnFirstLaunch(this)
                WakeWordService.start(this)
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Jarvis: $state", color = Color(0xFF38BDF8))
            if (reply.isNotBlank()) Text(reply, color = Color(0xFFF1F5F9))
            Button(
                onClick = {
                    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                    permLauncher.launch(perms.toTypedArray())
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
            ) { Text("Start \"Hey Jarvis\"", color = Color(0xFF0F172A)) }
            Button(onClick = { WakeWordService.triggerManually(this@MainActivity) }) { Text("Mic (manual)") }
            Button(onClick = { WakeWordService.stop(this@MainActivity) }) { Text("Stop") }
            Button(onClick = { OverlayPermissionHelper.requestIfNeeded(this@MainActivity) }) {
                Text("Allow floating overlay")
            }
        }
    }
}
