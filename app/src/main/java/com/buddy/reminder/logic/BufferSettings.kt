package com.buddy.reminder.data

import android.content.Context

/** User-customizable lead-time buffers + voice alert toggle (backs the Settings tab). */
class BufferSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)

    fun getBuffer(category: EventCategory): Int =
        prefs.getInt("buf_${category.name}", category.defaultBufferMins)

    fun setBuffer(category: EventCategory, minutes: Int) {
        prefs.edit().putInt("buf_${category.name}", minutes.coerceIn(0, 24 * 60)).apply()
    }

    fun all(): Map<EventCategory, Int> = EventCategory.values().associateWith { getBuffer(it) }

    fun resetBuffers() {
        val e = prefs.edit()
        EventCategory.values().forEach { e.remove("buf_${it.name}") }
        e.apply()
    }

    var voiceAlertsEnabled: Boolean
        get() = prefs.getBoolean("voice_alerts", true)
        set(value) = prefs.edit().putBoolean("voice_alerts", value).apply()

    /** True while the user wants "Hey Jarvis" listening on (cleared when they stop it). */
    var wakeServiceActive: Boolean
        get() = prefs.getBoolean("wake_service_active", false)
        set(value) = prefs.edit().putBoolean("wake_service_active", value).apply()

    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean("wake_word", true)
        set(value) = prefs.edit().putBoolean("wake_word", value).apply()
}
