package com.buddy.reminder.parser

import android.content.Context
import com.buddy.reminder.alarm.AlarmScheduler
import com.buddy.reminder.data.AppDatabase
import com.buddy.reminder.data.BufferSettings
import com.buddy.reminder.data.Priority
import com.buddy.reminder.data.ReminderEvent
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * transcript -> parse (Gemini, then offline regex) -> save to Room -> schedule alarm
 * -> returns the sentence Jarvis should speak back.
 */
/** What the voice flow needs after a command: the sentence to speak and the saved row. */
data class CommandResult(val reply: String, val event: ReminderEvent)

class CommandProcessor(context: Context) {

    private val app = context.applicationContext
    private val dao = AppDatabase.get(app).reminderDao()
    private val gemini = GeminiApiClient(app)
    private val settings = BufferSettings(app)

    suspend fun process(transcript: String, source: String = "voice"): String =
        processDetailed(transcript, source).reply

    suspend fun processDetailed(transcript: String, source: String = "voice"): CommandResult {
        val text = transcript.trim()
        require(text.isNotBlank()) { "Empty transcript" }

        val now = ZonedDateTime.now()
        val buffers = settings.all()

        var parsed: ParsedEvent? = null
        val ai = gemini.parse(text, now)
        if (ai != null) {
            parsed = EventClassifier.finalize(ai.title, ai.category, ai.eventAt, ai.details, buffers, now)
        }
        if (parsed == null) parsed = EventClassifier.classify(text, buffers, now)

        // A rule the user added (e.g. "Birthday", "Gym") takes over when its name is in the sentence.
        val custom = settings.matchCustomRule(text)
        if (custom != null && parsed.alarmTimestamp > 0L) {
            val nowMs = now.toInstant().toEpochMilli()
            var alarm = parsed.eventTimestamp - custom.minutes * 60_000L
            var trimmed = false
            if (alarm <= nowMs) {
                alarm = nowMs + 5_000L
                trimmed = custom.minutes > 0
            }
            parsed = parsed.copy(alarmTimestamp = alarm, bufferMinutes = custom.minutes, bufferTrimmed = trimmed)
        }
        val categoryName = custom?.name ?: parsed.category.name
        val priorityName = if (custom != null) Priority.MEDIUM.name else parsed.category.priority.name

        val event = ReminderEvent(
            title = parsed.title,
            category = categoryName,
            priority = priorityName,
            eventTimestamp = parsed.eventTimestamp,
            alarmTimestamp = parsed.alarmTimestamp,
            details = parsed.details,
            source = source
        )
        val id = dao.insert(event)
        val saved = event.copy(id = id)
        if (saved.hasAlarm) AlarmScheduler.schedule(app, saved)

        return CommandResult(confirmation(parsed, now), saved)
    }

    private fun confirmation(p: ParsedEvent, now: ZonedDateTime): String {
        val extra = if (p.details.isNotBlank()) " I also saved: ${p.details}." else ""
        if (p.alarmTimestamp == 0L) {
            return "Got it. I've saved your note: ${p.title}.$extra"
        }
        val zone: ZoneId = now.zone
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
        val event = Instant.ofEpochMilli(p.eventTimestamp).atZone(zone)
        val alarm = Instant.ofEpochMilli(p.alarmTimestamp).atZone(zone)

        val day = when (event.toLocalDate()) {
            now.toLocalDate() -> "today"
            now.toLocalDate().plusDays(1) -> "tomorrow"
            else -> "on " + event.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH))
        }
        val alertWord = if (p.category.priority.ordinal <= 1) "priority alert" else "reminder"

        val head = "Got it. I've noted your ${p.title} for ${event.format(timeFmt)} $day"
        return when {
            p.bufferTrimmed ->
                "$head. That's closer than the usual ${spokenBuffer(p.bufferMinutes)} buffer, so I'll alert you right away.$extra"
            p.bufferMinutes == 0 ->
                "$head and set a reminder for then.$extra"
            else ->
                "$head and set your $alertWord ${spokenBuffer(p.bufferMinutes)} early for ${alarm.format(timeFmt)}.$extra"
        }
    }

    private fun spokenBuffer(mins: Int): String =
        if (mins >= 60 && mins % 60 == 0) {
            val h = mins / 60
            "$h hour${if (h > 1) "s" else ""}"
        } else {
            "$mins minutes"
        }
}
