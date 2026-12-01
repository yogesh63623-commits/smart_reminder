package com.buddy.reminder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.ui.EventFormat
import com.buddy.reminder.ui.PermissionState
import com.buddy.reminder.ui.components.EventCard
import com.buddy.reminder.ui.components.JarvisLogo
import com.buddy.reminder.ui.components.JarvisSearchBar
import com.buddy.reminder.ui.components.PermissionBanner
import com.buddy.reminder.ui.components.SectionHeader
import com.buddy.reminder.ui.components.StatusBadge
import com.buddy.reminder.ui.theme.Jarvis
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen(
    events: List<ReminderEvent>,
    permissions: PermissionState,
    query: String,
    onQueryChange: (String) -> Unit,
    onEventClick: (ReminderEvent) -> Unit,
    onAllowNotifications: () -> Unit,
    onAllowMic: () -> Unit,
    onAllowExactAlarms: () -> Unit
) {
    val c = Jarvis.colors
    val today = LocalDate.now()
    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }

    val q = query.trim().lowercase()
    val searching = q.isNotEmpty()
    val matches = if (searching) {
        events.filter {
            it.title.lowercase().contains(q) || it.details.lowercase().contains(q) ||
                it.categoryLabel.lowercase().contains(q)
        }.sortedByDescending { it.eventTimestamp }
    } else emptyList()

    val active = events.filter { !it.isDone }
    val todays = active.filter { it.hasAlarm && EventFormat.dateOf(it.eventTimestamp) == today }
        .sortedBy { it.eventTimestamp }
    val later = active.filter { it.hasAlarm && EventFormat.dateOf(it.eventTimestamp).isAfter(today) }
        .sortedBy { it.eventTimestamp }
    val notes = active.filter { !it.hasAlarm }.sortedByDescending { it.createdAt }
    val past = events.filter {
        it.isDone || (it.hasAlarm && EventFormat.dateOf(it.eventTimestamp).isBefore(today))
    }.sortedByDescending { it.eventTimestamp }.take(10)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                JarvisLogo(40.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                    Text("$greeting 👋", color = c.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("Tap the mic or use the Jarvis tile", color = c.textMuted, fontSize = 13.sp, maxLines = 1)
                }
                StatusBadge("Jarvis Ready")
            }
        }
        item { JarvisSearchBar(query, onQueryChange, Modifier.padding(top = 8.dp)) }

        // Permission prompts: only while something is missing.
        if (!permissions.notifications) item {
            PermissionBanner("Turn on notifications", "Needed for the “Reminder set” banner and alarms.", "Allow", onAllowNotifications)
        }
        if (!permissions.mic) item {
            PermissionBanner("Allow microphone", "Lets Jarvis hear your reminders.", "Allow", onAllowMic)
        }
        if (!permissions.exactAlarms) item {
            PermissionBanner("Allow exact alarms", "Makes reminders fire on the minute.", "Allow", onAllowExactAlarms)
        }

        if (searching) {
            if (matches.isEmpty()) item { EmptyState("No matches for “${query.trim()}”.") }
            else eventSection("RESULTS (${matches.size})", matches, onEventClick)
        } else {
            if (events.isEmpty()) {
                item { EmptyState("Nothing here yet. Tap the mic and say “Remind me to call Mom in 10 minutes”.") }
            } else {
                if (todays.isNotEmpty()) eventSection("TODAY'S PRIORITY SCHEDULE", todays, onEventClick, live = true)
                else item { Column { SectionHeader("TODAY'S PRIORITY SCHEDULE", Modifier.padding(top = 12.dp)); EmptyLine("No reminders for today.") } }
                if (later.isNotEmpty()) eventSection("COMING UP", later, onEventClick)
                if (notes.isNotEmpty()) eventSection("NOTES", notes, onEventClick)
                if (past.isNotEmpty()) eventSection("PAST & DONE", past, onEventClick)
            }
        }
    }
}

private fun LazyListScope.eventSection(
    title: String,
    list: List<ReminderEvent>,
    onClick: (ReminderEvent) -> Unit,
    live: Boolean = false
) {
    item(key = "h_$title") { SectionHeader(title, Modifier.padding(top = 12.dp)) }
    items(list, key = { "${title}_${it.id}" }) { EventCard(it, onClick = { onClick(it) }, live = live) }
}

@Composable
private fun EmptyState(text: String) {
    Text(
        text,
        color = Jarvis.colors.textMuted,
        fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
    )
}

@Composable
private fun EmptyLine(text: String) {
    Column {
        Spacer(Modifier.height(8.dp))
        Text(text, color = Jarvis.colors.textMuted, fontSize = 14.sp)
    }
}
