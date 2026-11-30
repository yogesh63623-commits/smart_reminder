package com.buddy.reminder.parser

import com.buddy.reminder.data.EventCategory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

data class ParsedEvent(
    val title: String,
    val category: EventCategory,
    val eventTimestamp: Long,
    /** 0 = plain note, no alarm. */
    val alarmTimestamp: Long,
    val details: String,
    val bufferMinutes: Int,
    /** True when the event is closer than the buffer, so the alert fires right away. */
    val bufferTrimmed: Boolean
)

/**
 * Offline regex parser + the shared "apply priority buffer" step used by both the
 * regex path and the Gemini path.
 */
object EventClassifier {

    private val I = RegexOption.IGNORE_CASE

    // ---------- category ----------
    private val CATEGORY_RULES: List<Pair<EventCategory, Regex>> = listOf(
        EventCategory.FLIGHT to Regex("""\b(flight|airport|boarding|airline|airways|pnr)\b""", I),
        EventCategory.CONCERT to Regex("""\b(concert|gig|festival|live show|live event|live music)\b""", I),
        EventCategory.MOVIE to Regex("""\b(movie|film|cinema|theatre|theater|pvr|inox|show time)\b""", I),
        EventCategory.TRAIN_BUS to Regex("""\b(train|bus|railway|irctc|metro|coach)\b""", I),
        EventCategory.MEETING to Regex("""\b(google meet|gmeet|g meet|meeting|meet|call|zoom|teams|standup|stand-up|interview|webinar)\b""", I)
    )

    fun detectCategory(text: String): EventCategory =
        CATEGORY_RULES.firstOrNull { it.second.containsMatchIn(text) }?.first ?: EventCategory.GENERAL

    // ---------- cleaning ----------
    private val WAKE = Regex("""\b(?:(?:hey|hay|hi|okay|ok)\s+)?(?:jarvis|jervis)\b[,.!]?""", I)

    private val LEAD = Regex(
        """^\s*(?:please\s+)?(?:(?:can|could)\s+you\s+)?""" +
            """(?:(?:remind\s+me(?:\s+(?:about|to|of|that)\b)?|note\s+down|note|""" +
            """add(?:\s+a)?(?:\s+(?:note|reminder))?(?:\s+(?:for|about)\b)?|""" +
            """set(?:\s+a)?\s+reminder(?:\s+(?:for|about|to)\b)?|""" +
            """remember(?:\s+(?:that|to)\b)?|save|schedule)\b\s*)?""" +
            """(?:(?:my|the|a|an)\b\s*)?""",
        I
    )

    private val LEADING_JUNK = Regex("""^(?:(?:at|on|by|for|in|from|to|and|of|the)\s+|[,.;:\-\s]+)""", I)
    private val TRAILING_JUNK = Regex("""(?:\s+(?:at|on|by|for|in|from|to|and|of|the)|[,.;:\-\s]+)$""", I)

    // ---------- details ----------
    private val DETAIL_DIGIT = Regex(
        """\b(terminal|gate|seat|seats|platform|screen|coach|row|room|hall|pnr|bay)\s*(?:no\.?|number|#)?\s*([a-z]?\d+[a-z]?)\b""", I
    )
    private val DETAIL_LETTER = Regex("""\b(terminal|gate)\s+([a-z])(?=[\s,.]|$)""", I)
    private val NOTE_TAIL = Regex("""\bnotes?\s*[:\-]\s*(.+)$""", I)

    // ---------- time / date ----------
    private val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val REL = Regex("""\bin\s+(\d+(?:\.\d+)?|half an|an?)\s*(hours?|hrs?|minutes?|mins?)\b""", I)
    private val DAY_AFTER = Regex("""\bday after tomorrow\b""", I)
    private val TOMORROW = Regex("""\b(?:tomorrow|tomorow|tmrw)\b""", I)
    private val TONIGHT = Regex("""\btonight\b""", I)
    private val TODAY = Regex("""\btoday\b""", I)
    private val WEEKDAY = Regex(
        """\b(?:(on|next|this)\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""", I
    )
    private val DATE_DM = Regex("""\b(?:on\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTHS)[a-z]*\b""", I)
    private val DATE_MD = Regex("""\b(?:on\s+)?($MONTHS)[a-z]*\s+(\d{1,2})(?:st|nd|rd|th)?\b""", I)
    private val PART = Regex("""\b(?:in the\s+)?(morning|afternoon|evening|night)\b""", I)
    private val NOON = Regex("""\b(?:at\s+)?(noon|midnight)\b""", I)
    private val CLOCK_MER = Regex("""(?:\b(?:at|by|around)\s+)?\b(\d{1,2})(?::(\d{2}))?\s*([ap])\.?m\b\.?""", I)
    private val CLOCK_24 = Regex("""(?:\b(?:at|by)\s+)?\b(\d{1,2}):(\d{2})\b""", I)
    private val CLOCK_BARE = Regex("""\b(?:at|by)\s+(\d{1,2})\b""", I)

    private data class WhenResult(val rest: String, val at: ZonedDateTime?)

    private fun String.cut(m: MatchResult): String = replaceRange(m.range, " ")

    // =====================================================================
    // Public API
    // =====================================================================

    /** Full offline parse of a spoken / typed command. */
    fun classify(
        transcript: String,
        buffers: Map<EventCategory, Int> = EventCategory.defaultBuffers(),
        now: ZonedDateTime = ZonedDateTime.now()
    ): ParsedEvent {
        var work = WAKE.replace(transcript.trim(), " ").trim()
        val category = detectCategory(work)
        work = LEAD.replace(work, "")

        val (afterDetails, details) = extractDetails(work)
        val whenResult = extractWhen(afterDetails, now)
        val title = cleanTitle(whenResult.rest, category)

        return finalize(title, category, whenResult.at, details, buffers, now)
    }

    /** Applies the priority lead-time buffer. Shared by regex and Gemini paths. */
    fun finalize(
        title: String,
        category: EventCategory,
        eventAt: ZonedDateTime?,
        details: String,
        buffers: Map<EventCategory, Int>,
        now: ZonedDateTime = ZonedDateTime.now()
    ): ParsedEvent {
        val nowMs = now.toInstant().toEpochMilli()
        if (eventAt == null) {
            return ParsedEvent(title, category, nowMs, 0L, details, 0, false)
        }
        var buffer = buffers[category] ?: category.defaultBufferMins
        val eventMs = eventAt.toInstant().toEpochMilli()
        var alarm = eventMs - buffer * 60_000L
        var trimmed = false
        if (alarm <= nowMs && category == EventCategory.GENERAL && eventMs > nowMs) {
            // "Call mom in 10 minutes": a plain task fires at the time the user said, not early.
            alarm = eventMs
            buffer = 0
        } else if (alarm <= nowMs) {
            alarm = nowMs + 5_000L
            trimmed = buffer > 0
        }
        return ParsedEvent(title, category, eventMs, alarm, details, buffer, trimmed)
    }

    // =====================================================================
    // Internals
    // =====================================================================

    private fun extractDetails(input: String): Pair<String, String> {
        var s = input
        val parts = mutableListOf<String>()
        for (rx in listOf(DETAIL_DIGIT, DETAIL_LETTER)) {
            rx.findAll(s).forEach {
                val label = it.groupValues[1].replaceFirstChar { c -> c.uppercase() }
                parts += "$label ${it.groupValues[2].uppercase()}"
            }
            s = rx.replace(s, " ")
        }
        val note = NOTE_TAIL.find(s)
        if (note != null) {
            parts += note.groupValues[1].trim()
            s = s.cut(note)
        }
        return s to parts.joinToString(", ")
    }

    private fun extractWhen(input: String, now: ZonedDateTime): WhenResult {
        var s = input
        val zone = now.zone
        val today = now.toLocalDate()

        // 1) Relative: "in 2 hours", "in half an hour"
        val rel = REL.find(s)
        if (rel != null) {
            val q = rel.groupValues[1].lowercase()
            val qty = when (q) {
                "a", "an" -> 1.0
                "half an" -> 0.5
                else -> q.toDoubleOrNull() ?: 1.0
            }
            val unit = if (rel.groupValues[2].lowercase().startsWith("h")) 60 else 1
            return WhenResult(s.cut(rel), now.plusMinutes((qty * unit).toLong()))
        }

        // 2) Date
        var date: LocalDate? = null
        var weekdayIsToday = false
        var hint: String? = null
        var partHour: Int? = null

        val dayAfter = DAY_AFTER.find(s)
        if (dayAfter != null) {
            date = today.plusDays(2); s = s.cut(dayAfter)
        }
        if (date == null) {
            val m = TOMORROW.find(s)
            if (m != null) { date = today.plusDays(1); s = s.cut(m) }
        }
        if (date == null) {
            val m = TONIGHT.find(s)
            if (m != null) { date = today; hint = "pm"; partHour = 20; s = s.cut(m) }
        }
        if (date == null) {
            val m = TODAY.find(s)
            if (m != null) { date = today; s = s.cut(m) }
        }
        if (date == null) {
            val m = WEEKDAY.find(s)
            if (m != null) {
                val qualifier = m.groupValues[1].lowercase()
                val target = DayOfWeek.valueOf(m.groupValues[2].uppercase())
                var diff = (target.value - today.dayOfWeek.value + 7) % 7
                if (diff == 0 && qualifier == "next") diff = 7
                weekdayIsToday = diff == 0
                date = today.plusDays(diff.toLong())
                s = s.cut(m)
            }
        }
        if (date == null) {
            val dm = DATE_DM.find(s)
            val md = if (dm == null) DATE_MD.find(s) else null
            val parsed: Pair<Int, Int>? = when {
                dm != null -> monthIndex(dm.groupValues[2]) to (dm.groupValues[1].toIntOrNull() ?: 0)
                md != null -> monthIndex(md.groupValues[1]) to (md.groupValues[2].toIntOrNull() ?: 0)
                else -> null
            }
            if (parsed != null && parsed.first in 1..12) {
                val d = runCatching { LocalDate.of(today.year, parsed.first, parsed.second) }.getOrNull()
                if (d != null) {
                    date = if (d.isBefore(today)) d.plusYears(1) else d
                    s = if (dm != null) s.cut(dm) else s.cut(md!!)
                }
            }
        }

        // 3) Part of day ("in the evening")
        val part = PART.find(s)
        if (part != null) {
            when (part.groupValues[1].lowercase()) {
                "morning" -> { if (hint == null) hint = "am"; if (partHour == null) partHour = 9 }
                "afternoon" -> { if (hint == null) hint = "pm"; if (partHour == null) partHour = 15 }
                "evening" -> { if (hint == null) hint = "pm"; if (partHour == null) partHour = 18 }
                "night" -> { if (hint == null) hint = "pm"; if (partHour == null) partHour = 20 }
            }
            s = s.cut(part)
        }

        // 4) Clock time
        var h: Int? = null
        var min = 0
        var mer: Char? = null

        val mer12 = CLOCK_MER.find(s)
        if (mer12 != null) {
            val hh = mer12.groupValues[1].toIntOrNull()
            if (hh != null && hh in 1..12) {
                h = hh
                min = mer12.groupValues[2].toIntOrNull() ?: 0
                mer = mer12.groupValues[3].lowercase()[0]
                s = s.cut(mer12)
            }
        }
        if (h == null) {
            val noon = NOON.find(s)
            if (noon != null) {
                h = 12
                mer = if (noon.groupValues[1].equals("noon", true)) 'p' else 'a'
                s = s.cut(noon)
            }
        }
        if (h == null) {
            val c24 = CLOCK_24.find(s)
            if (c24 != null) {
                val hh = c24.groupValues[1].toIntOrNull()
                val mm = c24.groupValues[2].toIntOrNull()
                if (hh != null && mm != null && hh in 0..23 && mm in 0..59) {
                    h = hh; min = mm; s = s.cut(c24)
                }
            }
        }
        if (h == null) {
            val bare = CLOCK_BARE.find(s)
            if (bare != null) {
                val hh = bare.groupValues[1].toIntOrNull()
                if (hh != null && hh in 1..23) { h = hh; s = s.cut(bare) }
            }
        }

        if (h == null && date == null && partHour == null) return WhenResult(s, null)

        var at: ZonedDateTime = if (h != null) {
            resolveClock(h, min, mer, hint, date, now)
        } else {
            val d = date ?: today
            var z = d.atTime(partHour ?: 9, 0).atZone(zone)
            if (date == null && z.isBefore(now)) z = z.plusDays(1)
            z
        }
        if (weekdayIsToday && at.isBefore(now)) at = at.plusDays(7)
        return WhenResult(s, at)
    }

    private fun resolveClock(
        h: Int, m: Int, mer: Char?, hint: String?, date: LocalDate?, now: ZonedDateTime
    ): ZonedDateTime {
        val zone = now.zone
        val explicit = mer != null || h == 0 || h > 12
        val primaryHour = when {
            mer == 'a' -> h % 12
            mer == 'p' -> h % 12 + 12
            h == 0 || h > 12 -> h
            hint == "am" -> h % 12
            hint == "pm" -> h % 12 + 12
            h in 7..11 -> h      // "at 9"  -> morning
            h == 12 -> 12        // "at 12" -> noon
            else -> h + 12       // "at 4"  -> afternoon
        }
        val d = date ?: now.toLocalDate()
        var at = d.atTime(primaryHour, m).atZone(zone)
        if (date == null && at.isBefore(now)) {
            if (!explicit && hint == null) {
                val altHour = if (primaryHour >= 12) h % 12 else h % 12 + 12
                val alt = d.atTime(altHour, m).atZone(zone)
                if (!alt.isBefore(now)) return alt
            }
            at = at.plusDays(1)
        }
        return at
    }

    private fun monthIndex(abbr: String): Int =
        MONTHS.split("|").indexOf(abbr.lowercase().take(3)) + 1

    private fun cleanTitle(raw: String, category: EventCategory): String {
        var t = raw.replace(Regex("""\s+"""), " ").trim()
        var prev: String
        do {
            prev = t
            t = LEADING_JUNK.replace(t, "").trim()
            t = TRAILING_JUNK.replace(t, "").trim()
        } while (t != prev)
        if (t.isBlank()) t = category.label
        return t.replaceFirstChar { it.uppercase() }
    }
}
