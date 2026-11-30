package com.buddy.reminder

import android.Manifest
import android.content.Intent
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.buddy.reminder.alarm.AlarmScheduler
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.voice.VoiceInputActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Temporary home screen: saved events (live from Room) + shortcuts.
 * The 3-tab Figma UI replaces this next.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Home() }
    }

    @Composable
    private fun Home() {
        val ctx = LocalContext.current
        val events by AppDatabase.get(ctx).reminderDao().observeAll().collectAsState(initial = emptyList())

        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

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
                onClick = { startActivity(Intent(ctx, VoiceInputActivity::class.java)) },
                colors = ButtonDefaults.buttonColors(containerColor = CYAN)
            ) { Text("Talk to Jarvis", color = BG) }

            if (Build.VERSION.SDK_INT >= 33) {
                Button(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Allow notifications")
                }
            }
            if (!AlarmScheduler.canScheduleExact(ctx) && Build.VERSION.SDK_INT >= 31) {
                Button(onClick = { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }) {
                    Text("Allow exact alarms")
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("Saved (${events.size})", color = CYAN)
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
            val whenText = if (e.hasAlarm) fmt.format(Date(e.eventTimestamp)) else "Note"
            Text("${e.categoryEnum.label} · $whenText", color = MUTED)
            if (e.details.isNotBlank()) Text(e.details, color = MUTED)
        }
    }

    private companion object {
        val BG = Color(0xFF0F172A)
        val CARD = Color(0xFF1E293B)
        val CYAN = Color(0xFF38BDF8)
        val MUTED = Color(0xFF94A3B8)
    }
}
