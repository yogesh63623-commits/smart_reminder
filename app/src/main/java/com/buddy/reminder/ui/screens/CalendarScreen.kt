package com.buddy.reminder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@Composable
fun CalendarScreen(events: List<ReminderEvent>, onEventClick: (ReminderEvent) -> Unit) {
    val c = Jarvis.colors
    val today = LocalDate.now()
    val nowMs = System.currentTimeMillis()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val selected = today.plusDays(offset.toLong())

    val upcomingCount = events.count { it.hasAlarm && !it.isDone && it.eventTimestamp >= nowMs }
    val grouped = events
        .filter { it.hasAlarm && !it.isDone && !EventFormat.dateOf(it.eventTimestamp).isBefore(selected) }
        .sortedBy { it.eventTimestamp }
        .groupBy { EventFormat.dateOf(it.eventTimestamp) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Schedule Overview", color = c.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$upcomingCount upcoming priority reminder${if (upcomingCount == 1) "" else "s"}",
                    color = c.textMuted,
                    fontSize = 14.sp
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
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

        if (grouped.isEmpty()) {
            item {
                Text(
                    "Nothing scheduled from ${EventFormat.dayHeading(selected, today).lowercase().replaceFirstChar { it.uppercase() }} onwards.",
                    color = c.textMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        } else {
            for ((date, list) in grouped) {
                item(key = "day_$date") { SectionHeader(EventFormat.dayHeading(date, today), Modifier.padding(top = 12.dp)) }
                items(list, key = { "cal_${it.id}" }) { EventCard(it, onClick = { onEventClick(it) }) }
            }
        }
    }
}
