package com.buddy.reminder.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.buddy.reminder.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen alarm shown over the lock screen: time, reminder, orange Snooze, slide to stop.
 * The sound itself is played by [AlarmRingService]; this screen only sends Stop / Snooze to it.
 */
class AlarmRingActivity : ComponentActivity() {

    private var ring by mutableStateOf(RingData.from(null))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        ring = RingData.from(intent)
        val is24 = DateFormat.is24HourFormat(this)
        setContent {
            // Close when the alarm stops (Stop, Snooze, notification action or timeout).
            LaunchedEffect(Unit) {
                AlarmRingService.ringing.collect { if (!it) finish() }
            }
            AlarmScreen(
                ring = ring,
                is24Hour = is24,
                onSnooze = { send(AlarmRingService.ACTION_SNOOZE) },
                onStop = { send(AlarmRingService.ACTION_DISMISS) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ring = RingData.from(intent)
    }

    private fun send(action: String) {
        startService(ring.putInto(Intent(this, AlarmRingService::class.java)).setAction(action))
    }
}

private val AlarmBg = Color(0xFF000000)
private val PanelGrey = Color(0xFF2C2C2E)
private val Orange = Color(0xFFFF9F0A)

@Composable
private fun AlarmScreen(ring: RingData, is24Hour: Boolean, onSnooze: () -> Unit, onStop: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(ring.fireTs).atZone(zone)
    val clock = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm", Locale.ENGLISH).format(at)
    val ampm = if (is24Hour) "" else DateTimeFormatter.ofPattern("a", Locale.ENGLISH).format(at)

    Column(
        Modifier
            .fillMaxSize()
            .background(AlarmBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top lock indicator pill
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 22.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }

        Spacer(Modifier.height(56.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_jarvis_logo),
                contentDescription = "Jarvis",
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(10.dp))
            Text("Jarvis", color = Orange, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(verticalAlignment = Alignment.Bottom) {
            Text(clock, color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold)
            if (ampm.isNotEmpty()) {
                Text(
                    ampm, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, bottom = 22.dp)
                )
            }
        }

        Text(
            ring.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (ring.line.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                ring.line, color = Color(0xFF8E8E93), fontSize = 16.sp,
                textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.weight(1f))

        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(50))
                .background(Orange)
                .clickable(onClick = onSnooze),
            contentAlignment = Alignment.Center
        ) {
            Text("Remind me after ${AlarmRingService.SNOOZE_MINS}mins", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(20.dp))

        SlideToStop(onStop = onStop)

        Spacer(Modifier.height(16.dp))
    }
}

/** Track with a draggable thumb on the left; dragging it far enough to the right stops the alarm. */
@Composable
private fun SlideToStop(onStop: () -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val thumbOuterPx = with(density) { 100.dp.toPx() }      // 88dp thumb + 2 x 6dp padding
    var trackPx by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val maxX = (trackPx - thumbOuterPx).coerceAtLeast(1f)
    val progress = (dragX / maxX).coerceIn(0f, 1f)

    Box(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(50))
            .background(PanelGrey)
            .onSizeChanged { trackPx = it.width.toFloat() }
    ) {
        Text(
            "slide to stop",
            color = Color.White.copy(alpha = 0.75f * (1f - progress)),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 32.dp)
        )
        Box(
            Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .padding(6.dp)
                .size(width = 88.dp, height = 64.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        dragX = (dragX + delta).coerceIn(0f, maxX)
                    },
                    onDragStopped = {
                        if (dragX >= maxX * 0.8f) {
                            dragX = maxX
                            onStop()
                        } else {
                            val from = dragX
                            scope.launch { animate(from, 0f) { v, _ -> dragX = v } }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.ChevronRight, contentDescription = "Slide to stop", tint = Color.Black, modifier = Modifier.size(32.dp))
        }
    }
}
