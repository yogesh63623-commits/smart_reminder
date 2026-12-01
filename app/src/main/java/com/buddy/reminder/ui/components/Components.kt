package com.buddy.reminder.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddy.reminder.R
import com.buddy.reminder.data.ReminderEvent
import com.buddy.reminder.ui.EventFormat
import com.buddy.reminder.ui.theme.Jarvis

/** The JARVIS bell-and-clock logo (res/drawable-nodpi/ic_jarvis_logo.png). */
@Composable
fun JarvisLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_jarvis_logo),
        contentDescription = "Jarvis",
        modifier = modifier.size(size)
    )
}

@Composable
fun StatusBadge(text: String) {
    val c = Jarvis.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(c.pillBg)
            .border(1.dp, c.pillBorder, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(if (c.isDark) c.accent else c.primary, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, color = c.pillText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Jarvis.colors.section,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = modifier
    )
}

@Composable
fun JarvisSearchBar(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(shape)
            .background(c.searchBg)
            .border(1.dp, c.cardBorder, shape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text("Search notes & reminders…", color = c.textMuted, fontSize = 14.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = c.textPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = c.textMuted,
                modifier = Modifier.size(18.dp).clickable { onChange("") }
            )
        }
    }
}

/**
 * Ticking pill: "in 14m 22s" until the alert, "Due now" from the alert until the event time,
 * then "Passed". Only this pill recomposes every second.
 */
@Composable
fun CountdownPill(alarmTs: Long, eventTs: Long, modifier: Modifier = Modifier) {
    val now by produceState(initialValue = System.currentTimeMillis(), alarmTs, eventTs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val text = when {
        now < alarmTs -> "in " + EventFormat.countdown(alarmTs - now)
        now < maxOf(eventTs, alarmTs + 60_000L) -> "Due now"
        else -> "Passed"
    }
    AlertPill(text, modifier)
}

/** Small outlined pill, e.g. "Alert 3h early (3:00 PM)". */
@Composable
fun AlertPill(text: String, modifier: Modifier = Modifier, icon: ImageVector? = Icons.Filled.NotificationsActive) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(c.pillBg)
            .border(1.dp, c.pillBorder, shape)
            .padding(horizontal = 13.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = c.pillText, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = c.pillText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun IconTile(icon: ImageVector, size: Dp = 44.dp, round: Boolean = false, modifier: Modifier = Modifier) {
    val c = Jarvis.colors
    val shape = if (round) CircleShape else RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(c.tile)
            .border(1.dp, c.tileBorder, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = if (c.isDark) c.pillText else c.primary, modifier = Modifier.size(size * 0.46f))
    }
}

/** Reminder / note card (Figma "card-action"). */
@Composable
fun EventCard(event: ReminderEvent, onClick: () -> Unit, modifier: Modifier = Modifier, live: Boolean = false) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(20.dp)
    val alert = EventFormat.alertText(event)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (event.isDone) 0.55f else 1f)
            .clip(shape)
            .background(c.card)
            .border(1.dp, c.cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(17.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(EventFormat.icon(event.categoryEnum))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    event.title,
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (event.isDone) TextDecoration.LineThrough else null
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    EventFormat.subtitle(event),
                    color = c.textMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (alert != null || event.isDone || event.isCustomCategory) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (event.isCustomCategory) AlertPill(event.categoryLabel, icon = null)
                if (live && event.hasAlarm && !event.isDone) CountdownPill(event.alarmTimestamp, event.eventTimestamp)
                else if (alert != null) AlertPill(alert)
                if (event.isDone) AlertPill("Done", icon = null)
            }
        }
    }
}

/** Banner shown on Home only while a permission is missing. */
@Composable
fun PermissionBanner(title: String, text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val c = Jarvis.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.pillBg)
            .border(BorderStroke(1.dp, c.pillBorder), shape)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = c.textMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            action,
            color = c.onPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(c.primary)
                .clickable(onClick = onAction)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/** Glowing circular microphone button (Figma FAB). */
@Composable
fun MicFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Jarvis.colors
    Box(
        modifier = modifier
            .size(64.dp)
            .shadow(18.dp, CircleShape, ambientColor = c.primary, spotColor = c.primary)
            .background(c.primary.copy(alpha = 0.16f), CircleShape)
            .border(2.dp, c.primary.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(c.primary, if (c.isDark) c.accent else c.primary)))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Mic, contentDescription = "Talk to Jarvis", tint = c.onPrimary, modifier = Modifier.size(26.dp))
        }
    }
}

private data class Tab(val label: String, val on: ImageVector, val off: ImageVector)

private val TABS = listOf(
    Tab("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab("Calendar", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    Tab("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun JarvisBottomNav(selected: Int, onSelect: (Int) -> Unit) {
    val c = Jarvis.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.navBg)
            .navigationBarsPadding()
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
        Row(Modifier.fillMaxWidth().height(66.dp)) {
            TABS.forEachIndexed { i, tab ->
                val active = i == selected
                val tint = if (active) (if (c.isDark) c.accent else c.primary) else c.textMuted
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(66.dp)
                        .clickable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(if (active) tab.on else tab.off, contentDescription = tab.label, tint = tint, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        color = tint,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
