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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddy.reminder.data.BufferSettings
import com.buddy.reminder.data.CustomRule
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
    var customRules by remember { mutableStateOf(settings.customRules()) }
    var dialog by remember { mutableStateOf<RuleDialogState?>(null) }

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
                RuleRow(
                    icon = EventFormat.icon(cat),
                    label = EventFormat.ruleLabel(cat),
                    minutes = buffers[cat] ?: cat.defaultBufferMins,
                    onClick = { dialog = RuleDialogState.BuiltIn(cat) }
                )
            }
            customRules.forEach { rule ->
                Divider()
                RuleRow(
                    icon = Icons.Filled.Bookmark,
                    label = rule.name,
                    minutes = rule.minutes,
                    onClick = { dialog = RuleDialogState.Custom(rule) },
                    onDelete = {
                        settings.deleteCustom(rule.name)
                        customRules = settings.customRules()
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap a rule to change it. Say a rule's name in a reminder (like \"gym at 6 pm\") to use it. Applies to new reminders.",
                color = c.textMuted,
                fontSize = 12.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { dialog = RuleDialogState.Add }) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = c.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add rule", color = c.primary)
                }
                TextButton(onClick = { settings.resetBuffers(); buffers = settings.all() }) {
                    Text("Reset built-in rules", color = c.textMuted)
                }
            }
        }
    }

    dialog?.let { state ->
        when (state) {
            is RuleDialogState.BuiltIn -> RuleDialog(
                title = "${EventFormat.ruleLabel(state.cat)} alert",
                initialName = null,
                initialMinutes = buffers[state.cat] ?: state.cat.defaultBufferMins,
                onDismiss = { dialog = null },
                onDelete = null,
                onSave = { _, mins ->
                    settings.setBuffer(state.cat, mins)
                    buffers = settings.all()
                    dialog = null
                    null
                }
            )
            is RuleDialogState.Custom -> RuleDialog(
                title = "Edit rule",
                initialName = state.rule.name,
                initialMinutes = state.rule.minutes,
                onDismiss = { dialog = null },
                onDelete = {
                    settings.deleteCustom(state.rule.name)
                    customRules = settings.customRules()
                    dialog = null
                },
                onSave = { name, mins ->
                    val err = settings.saveCustom(state.rule.name, name, mins)
                    if (err == null) { customRules = settings.customRules(); dialog = null }
                    err
                }
            )
            RuleDialogState.Add -> RuleDialog(
                title = "Add rule",
                initialName = "",
                initialMinutes = 60,
                onDismiss = { dialog = null },
                onDelete = null,
                onSave = { name, mins ->
                    val err = settings.saveCustom(null, name, mins)
                    if (err == null) { customRules = settings.customRules(); dialog = null }
                    err
                }
            )
        }
    }
}

private sealed interface RuleDialogState {
    class BuiltIn(val cat: EventCategory) : RuleDialogState
    class Custom(val rule: CustomRule) : RuleDialogState
    object Add : RuleDialogState
}

@Composable
private fun RuleRow(
    icon: ImageVector,
    label: String,
    minutes: Int,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val c = Jarvis.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, size = 36.dp, round = true)
        Spacer(Modifier.width(12.dp))
        Text(label, color = c.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        AlertPill("${EventFormat.longBuffer(minutes)}${if (minutes > 0) " early" else ""}", icon = null)
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete rule", tint = Color(0xFFD93025))
            }
        }
    }
}

/** Name (custom rules only) + number + Minutes/Hours. [onSave] returns an error text or null when saved. */
@Composable
private fun RuleDialog(
    title: String,
    initialName: String?,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (name: String, minutes: Int) -> String?
) {
    val c = Jarvis.colors
    var name by remember { mutableStateOf(initialName.orEmpty()) }
    var hours by remember { mutableStateOf(initialMinutes > 0 && initialMinutes % 60 == 0) }
    var text by remember {
        mutableStateOf((if (initialMinutes > 0 && initialMinutes % 60 == 0) initialMinutes / 60 else initialMinutes).toString())
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.background,
        title = { Text(title, color = c.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (initialName != null) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(24); error = null },
                        label = { Text("Name (e.g. Birthday, Doctor, Gym)") },
                        singleLine = true
                    )
                }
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
                Text("0 = alert exactly at the event time. Max 7 days.", color = c.textMuted, fontSize = 12.sp)
                error?.let { Text(it, color = Color(0xFFD93025), fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = text.toIntOrNull() ?: 0
                error = onSave(name, if (hours) n * 60 else n)
            }) { Text("Save", color = c.primary) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFD93025)) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
            }
        }
    )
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
