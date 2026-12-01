package com.buddy.reminder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddy.reminder.data.BufferSettings
import com.buddy.reminder.data.EventCategory
import com.buddy.reminder.ui.EventFormat
import com.buddy.reminder.ui.PermissionState
import com.buddy.reminder.ui.components.AlertPill
import com.buddy.reminder.ui.components.IconTile
import com.buddy.reminder.ui.components.SectionHeader
import com.buddy.reminder.ui.theme.Jarvis

@Composable
fun SettingsScreen(
    permissions: PermissionState,
    onAllowNotifications: () -> Unit,
    onAllowMic: () -> Unit,
    onAllowExactAlarms: () -> Unit
) {
    val c = Jarvis.colors
    val ctx = LocalContext.current
    val settings = remember { BufferSettings(ctx) }
    var buffers by remember { mutableStateOf(settings.all()) }
    var editing by remember { mutableStateOf<EventCategory?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Jarvis Settings", color = c.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        SettingsCard {
            SectionHeader("PERMISSIONS")
            Spacer(Modifier.height(8.dp))
            PermissionRow("Notifications", "Heads-up banner and alarms", permissions.notifications, onAllowNotifications)
            Divider()
            PermissionRow("Microphone", "Voice commands", permissions.mic, onAllowMic)
            Divider()
            PermissionRow("Exact alarms", "Fire reminders on the minute", permissions.exactAlarms, onAllowExactAlarms)
        }

        SettingsCard {
            SectionHeader("PRIORITY BUFFER RULES")
            Spacer(Modifier.height(4.dp))
            EventCategory.values().forEachIndexed { i, cat ->
                if (i > 0) Divider()
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(EventFormat.icon(cat), size = 36.dp, round = true)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        EventFormat.ruleLabel(cat),
                        color = c.textPrimary,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    val mins = buffers[cat] ?: cat.defaultBufferMins
                    AlertPill(
                        "${EventFormat.longBuffer(mins)}${if (mins > 0) " early" else ""}",
                        icon = null,
                        modifier = Modifier.clickable { editing = cat }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap a rule to set minutes or hours. Applies to new reminders.",
                color = c.textMuted,
                fontSize = 12.sp
            )
            TextButton(onClick = { settings.resetBuffers(); buffers = settings.all() }) {
                Text("Reset to defaults", color = c.primary)
            }
        }
    }

    editing?.let { cat ->
        val current = buffers[cat] ?: cat.defaultBufferMins
        var hours by remember(cat) { mutableStateOf(current > 0 && current % 60 == 0) }
        var text by remember(cat) {
            mutableStateOf((if (current > 0 && current % 60 == 0) current / 60 else current).toString())
        }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = c.background,
            title = { Text("${EventFormat.ruleLabel(cat)} alert", color = c.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                        label = { Text(if (hours) "Hours before the event" else "Minutes before the event") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnitChip("Minutes", !hours) { hours = false }
                        UnitChip("Hours", hours) { hours = true }
                    }
                    Text("0 = alert exactly at the event time. Max 24 hours.", color = c.textMuted, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = text.toIntOrNull() ?: 0
                    settings.setBuffer(cat, if (hours) n * 60 else n)
                    buffers = settings.all()
                    editing = null
                }) { Text("Save", color = c.primary) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel", color = c.textMuted) } }
        )
    }
}

@Composable
private fun UnitChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Jarvis.colors
    Text(
        label,
        color = if (selected) c.onPrimary else c.primary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) c.primary else c.pillBg)
            .border(1.dp, if (selected) c.primary else c.pillBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.cardBorder, shape)
            .padding(horizontal = 17.dp, vertical = 14.dp)
    ) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Jarvis.colors.divider))
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onAllow: () -> Unit) {
    val c = Jarvis.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = c.textMuted, fontSize = 12.sp)
        }
        if (granted) {
            Text("Allowed", color = c.success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text(
                "Allow",
                color = c.onPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.primary)
                    .clickable(onClick = onAllow)
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }
    }
}
