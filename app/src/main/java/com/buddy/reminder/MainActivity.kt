package com.buddy.reminder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.buddy.reminder.alarm.AlarmScheduler
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.voice.VoiceInputActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Temporary home screen: every saved reminder and note (live from Room) plus shortcuts.
 * The 3-tab Figma UI replaces this next.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val askMicOnOpen = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true
        setContent { Home(askMicOnOpen) }
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @Composable
    private fun Home(askMicOnOpen: Boolean) {
        val ctx = LocalContext.current
        val events by AppDatabase.get(ctx).reminderDao().observeAll().collectAsState(initial = emptyList())
        var micGranted by remember { mutableStateOf(hasMic()) }
        var startAfterGrant by remember { mutableStateOf(false) }

        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            micGranted = ok
            if (ok && startAfterGrant) startActivity(Intent(ctx, VoiceInputActivity::class.java))
            startAfterGrant = false
        }

        // Opened from the tile because the mic permission was missing.
        LaunchedEffect(Unit) {
            if (askMicOnOpen && !micGranted) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        Column(
            modifier = Modifier.fillMaxSize().background(BG).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Jarvis", color = CYAN)
            Text(
                "Add the Jarvis tile: swipe down twice, tap the pencil icon, and drag \"Jarvis\" into your tiles.",
                color = MUTED
            )
            Button(
                onClick = {
                    if (micGranted) {
                        startActivity(Intent(ctx, VoiceInputActivity::class.java))
                    } else {
                        startAfterGrant = true
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = CYAN)
            ) { Text("Talk to Jarvis", color = BG) }

            if (!micGranted) {
                Button(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text("Allow microphone")
                }
            }
            if (Build.VERSION.SDK_INT >= 33) {
                Button(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Allow notifications")
                }
            }
            if (Build.VERSION.SDK_INT >= 31 && !AlarmScheduler.canScheduleExact(ctx)) {
                Button(onClick = { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }) {
                    Text("Allow exact alarms")
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("Reminders & notes (${events.size})", color = CYAN)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(events, key = { it.id }) { EventCard(it) }
            }
        }
    }

    @Composable
    private fun EventCard(e: ReminderEvent) {
        val fmt = SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault())
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(CARD, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Text(e.title, color = Color(0xFFF1F5F9))
            val whenText = if (e.hasAlarm) "Reminder · ${fmt.format(Date(e.eventTimestamp))}" else "Note"
            Text("${e.categoryEnum.label} · $whenText", color = MUTED)
            if (e.details.isNotBlank()) Text(e.details, color = MUTED)
        }
    }

    companion object {
        /** Set by the tile when RECORD_AUDIO is missing, so the app asks for it on open. */
        const val EXTRA_REQUEST_MIC = "request_mic"

        private val BG = Color(0xFF0F172A)
        private val CARD = Color(0xFF1E293B)
        private val CYAN = Color(0xFF38BDF8)
        private val MUTED = Color(0xFF94A3B8)
    }
}
