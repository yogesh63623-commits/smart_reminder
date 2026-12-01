package com.buddy.reminder.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A rule the user added themselves, e.g. "Birthday" -> 1 day before. */
data class CustomRule(val name: String, val minutes: Int)

/**
 * Lead-time buffers (minutes) for the built-in categories plus user-added rules.
 * Everything is stored in SharedPreferences and read by CommandProcessor when a reminder is scheduled.
 */
class BufferSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)

    // ---------------- built-in rules ----------------

    fun getBuffer(category: EventCategory): Int =
        prefs.getInt("buf_${category.name}", category.defaultBufferMins)

    fun setBuffer(category: EventCategory, minutes: Int) {
        prefs.edit().putInt("buf_${category.name}", minutes.coerceIn(0, MAX_MINUTES)).apply()
    }

    fun all(): Map<EventCategory, Int> = EventCategory.values().associateWith { getBuffer(it) }

    /** Puts the built-in rules back to their defaults. Custom rules are kept. */
    fun resetBuffers() {
        val e = prefs.edit()
        EventCategory.values().forEach { e.remove("buf_${it.name}") }
        e.apply()
    }

    // ---------------- custom rules ----------------

    fun customRules(): List<CustomRule> {
        val raw = prefs.getString(KEY_CUSTOM, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                CustomRule(o.getString("name"), o.getInt("minutes"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Adds a rule ([oldName] == null) or edits one. Returns an error message, or null when saved.
     */
    fun saveCustom(oldName: String?, name: String, minutes: Int): String? {
        val clean = name.replace(Regex("""\s+"""), " ").trim().take(24)
        if (clean.isEmpty()) return "Enter a name"
        val clash = EventCategory.values().any {
            it.name.equals(clean, true) || it.label.equals(clean, true)
        }
        if (clash) return "That name is already a built-in rule"
        val current = customRules()
        if (current.any { it.name.equals(clean, true) && !it.name.equals(oldName, true) }) {
            return "You already have a rule with that name"
        }
        val rule = CustomRule(clean, minutes.coerceIn(0, MAX_MINUTES))
        val next = if (oldName == null) current + rule
        else current.map { if (it.name.equals(oldName, true)) rule else it }
        writeCustom(next)
        return null
    }

    fun deleteCustom(name: String) {
        writeCustom(customRules().filterNot { it.name.equals(name, true) })
    }

    /** The custom rule whose name appears in what the user said, if any (longest name wins). */
    fun matchCustomRule(text: String): CustomRule? =
        customRules()
            .sortedByDescending { it.name.length }
            .firstOrNull {
                Regex("""\b${Regex.escape(it.name)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            }

    private fun writeCustom(rules: List<CustomRule>) {
        val arr = JSONArray()
        rules.forEach { arr.put(JSONObject().put("name", it.name).put("minutes", it.minutes)) }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    companion object {
        const val MAX_MINUTES = 7 * 24 * 60      // up to a week
        private const val KEY_CUSTOM = "custom_rules"
    }
}
