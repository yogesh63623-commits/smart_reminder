package com.buddy.reminder.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Priority(val label: String) {
    CRITICAL("Critical"),
    HIGH("High"),
    MEDIUM("Medium"),
    STANDARD("Standard");

    companion object {
        fun fromName(name: String?): Priority =
            values().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STANDARD
    }
}

/** Category -> priority + default lead-time buffer (minutes before the event). */
enum class EventCategory(
    val label: String,
    val priority: Priority,
    val defaultBufferMins: Int
) {
    FLIGHT("Flight", Priority.CRITICAL, 180),
    CONCERT("Concert", Priority.HIGH, 120),
    TRAIN_BUS("Train / Bus", Priority.HIGH, 60),
    MOVIE("Movie", Priority.MEDIUM, 45),
    MEETING("Meeting", Priority.MEDIUM, 15),
    GENERAL("Note", Priority.STANDARD, 10);

    companion object {
        fun fromName(name: String?): EventCategory =
            values().firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: GENERAL

        /** Built-in label, or the user's own rule name (e.g. "Birthday") when it is not a built-in. */
        fun labelFor(name: String?): String {
            val builtIn = values().firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) }
            return builtIn?.label ?: name?.trim().orEmpty().ifBlank { GENERAL.label }
        }

        fun isBuiltIn(name: String?): Boolean =
            values().any { it.name.equals(name?.trim(), ignoreCase = true) }

        fun defaultBuffers(): Map<EventCategory, Int> =
            values().associateWith { it.defaultBufferMins }
    }
}

/**
 * One row = one note or reminder.
 * alarmTimestamp == 0 means "plain note, no alarm".
 */
@Entity(
    tableName = "internal_events",
    indices = [Index("eventTimestamp"), Index("alarmTimestamp")]
)
data class ReminderEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val category: String = EventCategory.GENERAL.name,
    val priority: String = Priority.STANDARD.name,
    val eventTimestamp: Long,
    val alarmTimestamp: Long = 0L,
    val details: String = "",
    val isDone: Boolean = false,
    val source: String = "voice",
    val createdAt: Long = System.currentTimeMillis()
) {
    val categoryEnum: EventCategory get() = EventCategory.fromName(category)
    val priorityEnum: Priority get() = Priority.fromName(priority)
    val hasAlarm: Boolean get() = alarmTimestamp > 0L

    /** Shown in the UI: built-in label or the user's custom rule name. */
    val categoryLabel: String get() = EventCategory.labelFor(category)
    val isCustomCategory: Boolean get() = !EventCategory.isBuiltIn(category)
}
