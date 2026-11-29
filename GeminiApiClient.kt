package com.buddy.reminder.parser

import android.content.Context
import com.buddy.reminder.data.EventCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class GeminiParse(
    val title: String,
    val category: EventCategory,
    val eventAt: ZonedDateTime?,
    val details: String
)

/**
 * Gemini REST parser. Key is read from assets/gemini_key.txt (written by Gradle preBuild
 * from the GEMINI_API_KEY env var). Returns null on ANY failure so the caller can fall
 * back to the offline regex parser.
 *
 * NOTE: if Google has retired the model name below, calls return 404 -> null -> regex
 * fallback keeps working. Change [model] (e.g. "gemini-2.5-flash") to restore AI parsing.
 */
class GeminiApiClient(
    context: Context,
    private val model: String = "gemini-1.5-flash"
) {
    private val appContext = context.applicationContext

    private val apiKey: String by lazy {
        runCatching {
            appContext.assets.open("gemini_key.txt").bufferedReader().use { it.readText() }.trim()
        }.getOrDefault("")
    }

    val isConfigured: Boolean get() = apiKey.isNotBlank()

    suspend fun parse(transcript: String, now: ZonedDateTime = ZonedDateTime.now()): GeminiParse? =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext null
            var conn: HttpURLConnection? = null
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 6_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                conn.outputStream.use { it.write(buildBody(transcript, now).toByteArray()) }
                if (conn.responseCode != 200) return@withContext null

                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val text = JSONObject(response)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text")
                toResult(text, now)
            } catch (e: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }

    private fun buildBody(transcript: String, now: ZonedDateTime): String {
        val prompt = """
            You parse spoken voice commands for a reminder app. Return ONLY a JSON object.
            Current local date-time: ${now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)} (${now.dayOfWeek}).

            JSON fields:
            - "title": short clean event or task name, no filler words (e.g. "Flight", "Google Meet", "Call mom").
            - "category": one of FLIGHT, CONCERT, TRAIN_BUS, MOVIE, MEETING, GENERAL.
            - "date": "yyyy-MM-dd" or null if no date is mentioned.
            - "time": 24-hour "HH:mm" or null if no time is mentioned.
            - "details": extra context like terminal, gate, seat, platform, room, notes; empty string if none.

            Resolve words like "tomorrow" or "next Friday" against the current date.
            Do not subtract any lead time; give the actual event time.

            Command: "$transcript"
        """.trimIndent()

        val part = JSONObject().put("text", prompt)
        val content = JSONObject().put("parts", JSONArray().put(part))
        val gen = JSONObject()
            .put("temperature", 0.1)
            .put("responseMimeType", "application/json")
        return JSONObject()
            .put("contents", JSONArray().put(content))
            .put("generationConfig", gen)
            .toString()
    }

    private fun toResult(rawText: String, now: ZonedDateTime): GeminiParse? {
        val cleaned = rawText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = JSONObject(cleaned)

        val title = obj.optString("title").trim()
        if (title.isBlank() || title.equals("null", true)) return null

        val category = EventCategory.fromName(obj.optString("category"))
        val details = obj.optString("details").trim().let { if (it.equals("null", true)) "" else it }

        val date = obj.optString("date").takeIf { it.isNotBlank() && it != "null" }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val time = obj.optString("time").takeIf { it.isNotBlank() && it != "null" }
            ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

        val eventAt: ZonedDateTime? = if (date == null && time == null) {
            null
        } else {
            val d = date ?: now.toLocalDate()
            val t = time ?: LocalTime.of(9, 0)
            var z = d.atTime(t).atZone(now.zone)
            if (date == null && z.isBefore(now)) z = z.plusDays(1)
            z
        }
        return GeminiParse(title.replaceFirstChar { it.uppercase() }, category, eventAt, details)
    }
}
