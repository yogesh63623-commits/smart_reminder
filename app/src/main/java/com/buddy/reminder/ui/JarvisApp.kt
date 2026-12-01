package com.buddy.reminder.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.buddy.reminder.alarm.AlarmScheduler
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.ui.components.JarvisBottomNav
import com.buddy.reminder.ui.components.MicFab
import com.buddy.reminder.ui.screens.CalendarScreen
import com.buddy.reminder.ui.screens.HomeScreen
import com.buddy.reminder.ui.screens.SettingsScreen
import com.buddy.reminder.ui.theme.Jarvis
import com.buddy.reminder.voice.VoiceInputActivity
import kotlinx.coroutines.launch

/**
 * Root of the app: three tabs (Home / Calendar / Settings), the glowing mic button,
 * and the actions on a tapped reminder. Everything reads the Room `Flow`, so a reminder or note
 * added through the Quick Settings tile shows up here immediately.
 *
 * [resumeTick] changes every time the activity resumes, so permission state is re-read after the
 * user comes back from a system dialog or Settings screen.
 */
@Composable
fun JarvisApp(resumeTick: Int, askMicOnOpen: Boolean) {
    val c = Jarvis.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.get(ctx).reminderDao() }
    val events by dao.observeAll().collectAsState(initial = emptyList())

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<ReminderEvent?>(null) }
    var localTick by remember { mutableIntStateOf(0) }
    val permissions = remember(resumeTick, localTick) { PermissionState.read(ctx) }
    var startVoiceAfterMic by remember { mutableStateOf(false) }

    fun openVoice() = ctx.startActivity(Intent(ctx, VoiceInputActivity::class.java))

    fun openAppNotificationSettings() {
        val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        ctx.startActivity(i)
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        localTick++
        if (ok && startVoiceAfterMic) openVoice()
        startVoiceAfterMic = false
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        localTick++
        if (!ok) openAppNotificationSettings()
    }

    val allowNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else openAppNotificationSettings()
    }
    val allowMic: () -> Unit = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    val allowExact: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 31) {
            ctx.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
            )
        }
    }
    val talk: () -> Unit = {
        if (permissions.mic) openVoice() else { startVoiceAfterMic = true; micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }

    // Opened from the Quick Settings tile because the microphone permission was missing.
    LaunchedEffect(Unit) {
        if (askMicOnOpen && !permissions.mic) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).statusBarsPadding()) {
                when (tab) {
                    0 -> HomeScreen(
                        events = events,
                        permissions = permissions,
                        query = query,
                        onQueryChange = { query = it },
                        onEventClick = { selected = it },
                        onAllowNotifications = allowNotifications,
                        onAllowMic = allowMic,
                        onAllowExactAlarms = allowExact
                    )
                    1 -> CalendarScreen(
                        events = events,
                        onEventClick = { selected = it },
                        onDelete = { e ->
                            scope.launch {
                                AlarmScheduler.cancel(ctx, e.id)
                                dao.deleteById(e.id)
                            }
                        }
                    )
                    else -> SettingsScreen(
                        permissions = permissions,
                        onAllowNotifications = allowNotifications,
                        onAllowMic = allowMic,
                        onAllowExactAlarms = allowExact
                    )
                }
            }
            JarvisBottomNav(selected = tab, onSelect = { tab = it })
        }
        MicFab(
            onClick = talk,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 66.dp + navInset + 10.dp)
        )
    }

    selected?.let { e ->
        var title by remember(e.id) { mutableStateOf(e.title) }
        var details by remember(e.id) { mutableStateOf(e.details) }
        AlertDialog(
            onDismissRequest = { selected = null },
            containerColor = c.background,
            title = { Text("Details", color = c.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("Title") }, singleLine = true
                    )
                    OutlinedTextField(
                        value = details, onValueChange = { details = it },
                        label = { Text("Notes") }, maxLines = 4
                    )
                    Text(
                        "${e.categoryLabel} · ${EventFormat.subtitle(e)}${EventFormat.alertText(e)?.let { "\n$it" } ?: ""}",
                        color = c.textMuted
                    )
                    TextButton(onClick = {
                        selected = null
                        scope.launch {
                            val nowDone = !e.isDone
                            dao.setDone(e.id, nowDone)
                            if (nowDone) AlarmScheduler.cancel(ctx, e.id)
                            else if (e.hasAlarm && e.alarmTimestamp > System.currentTimeMillis()) {
                                AlarmScheduler.schedule(ctx, e.copy(isDone = false))
                            }
                        }
                    }) { Text(if (e.isDone) "Mark not done" else "Mark done", color = c.primary) }
                    Text("Swipe a card in Schedule to delete it.", color = c.textMuted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    selected = null
                    scope.launch {
                        val updated = e.copy(title = title.trim().ifBlank { e.title }, details = details.trim())
                        dao.update(updated)
                        if (updated.hasAlarm && !updated.isDone && updated.alarmTimestamp > System.currentTimeMillis()) {
                            AlarmScheduler.schedule(ctx, updated)   // refresh the title the alarm will show
                        }
                    }
                }) { Text("Save", color = c.primary) }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Close", color = c.textMuted) } }
        )
    }
}
