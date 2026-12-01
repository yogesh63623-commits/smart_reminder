package com.buddy.reminder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.ui.EventFormat
import com.buddy.reminder.ui.components.EventCard
import com.buddy.reminder.ui.components.SectionHeader
import com.buddy.reminder.ui.theme.Jarvis
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Schedule tab with two sections: Reminders (upcoming first, soonest at the top) and Notes.
 * Tap an item to view / edit it; swipe it sideways to delete it (done or upcoming).
 */
@Composable
fun CalendarScreen(
    events: List<ReminderEvent>,
    onEventClick: (ReminderEvent) -> Unit,
    onDelete: (ReminderEvent) -> Unit
) {
    val c = Jarvis.colors
    val today = LocalDate.now()
    val nowMs = System.currentTimeMillis()
    var section by rememberSaveable { mutableIntStateOf(0) }     // 0 = Reminders, 1 = Notes
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val selected = today.plusDays(offset.toLong())

    val reminders = events.filter { it.hasAlarm }
    val notes = events.filter { !it.hasAlarm }
        .sortedWith(compareBy<ReminderEvent> { it.isDone }.thenByDescending { it.createdAt })

    // Upcoming first, soonest at the top, grouped by day from the chosen day onwards.
    val upcoming = reminders
        .filter { !it.isDone && it.eventTimestamp >= nowMs && !EventFormat.dateOf(it.eventTimestamp).isBefore(selected) }
        .sortedBy { it.eventTimestamp }
        .groupBy { EventFormat.dateOf(it.eventTimestamp) }
    val upcomingCount = reminders.count { !it.isDone && it.eventTimestamp >= nowMs }
    val earlier = reminders.filter { !it.isDone && it.eventTimestamp < nowMs }.sortedByDescending { it.eventTimestamp }
    val completed = reminders.filter { it.isDone }.sortedByDescending { it.eventTimestamp }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Schedule Overview", color = c.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (section == 0) "$upcomingCount upcoming reminder${if (upcomingCount == 1) "" else "s"}"
                    else "${notes.size} note${if (notes.size == 1) "" else "s"}",
                    color = c.textMuted,
                    fontSize = 14.sp
                )
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SectionTab("Reminders", section == 0, Modifier.weight(1f)) { section = 0 }
                SectionTab("Notes", section == 1, Modifier.weight(1f)) { section = 1 }
            }
        }

        if (section == 0) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (i in 0..6) {
                        val day = today.plusDays(i.toLong())
                        val active = i == offset
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(shape)
                                .background(if (active) c.primary else c.card)
                                .border(1.dp, if (active) c.primary else c.cardBorder, shape)
                                .clickable { offset = i },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                                color = if (active) c.onPrimary else c.textMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                day.dayOfMonth.toString(),
                                color = if (active) c.onPrimary else c.textPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (upcoming.isEmpty()) {
                item {
                    Text(
                        "No upcoming reminders from ${EventFormat.dayHeading(selected, today).lowercase().replaceFirstChar { it.uppercase() }} onwards.",
                        color = c.textMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            for ((date, list) in upcoming) {
                item(key = "day_$date") { SectionHeader(EventFormat.dayHeading(date, today), Modifier.padding(top = 8.dp)) }
                items(list, key = { "up_${it.id}" }) { SwipeToDeleteCard(it, onEventClick, onDelete) }
            }
            if (earlier.isNotEmpty()) {
                item(key = "hdr_earlier") { SectionHeader("EARLIER", Modifier.padding(top = 8.dp)) }
                items(earlier, key = { "ea_${it.id}" }) { SwipeToDeleteCard(it, onEventClick, onDelete) }
            }
            if (completed.isNotEmpty()) {
                item(key = "hdr_done") { SectionHeader("COMPLETED", Modifier.padding(top = 8.dp)) }
                items(completed, key = { "dn_${it.id}" }) { SwipeToDeleteCard(it, onEventClick, onDelete) }
            }
        } else {
            if (notes.isEmpty()) {
                item {
                    Text(
                        "No notes yet. Say \"note down ...\" with the mic.",
                        color = c.textMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            items(notes, key = { "nt_${it.id}" }) { SwipeToDeleteCard(it, onEventClick, onDelete) }
        }
    }
}

@Composable
private fun SectionTab(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(42.dp)
            .clip(shape)
            .background(if (active) c.primary else c.card)
            .border(1.dp, if (active) c.primary else c.cardBorder, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) c.onPrimary else c.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** Swipe either way to delete; tapping the card opens details instead. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteCard(
    event: ReminderEvent,
    onClick: (ReminderEvent) -> Unit,
    onDelete: (ReminderEvent) -> Unit
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled) {
                onDelete(event)
                true
            } else false
        }
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val fromStart = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFE5484D))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (fromStart) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
    ) {
        EventCard(event, onClick = { onClick(event) })
    }
}
