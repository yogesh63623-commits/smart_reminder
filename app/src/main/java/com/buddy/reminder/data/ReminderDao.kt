package com.buddy.reminder.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    // ---- Reactive reads (Flow DAOs are intentionally NOT suspend) ----

    @Query("SELECT * FROM internal_events ORDER BY isDone ASC, eventTimestamp ASC")
    fun observeAll(): Flow<List<ReminderEvent>>

    /** Upcoming, not-done events that have an alarm (Home tab). */
    @Query(
        "SELECT * FROM internal_events " +
            "WHERE alarmTimestamp > 0 AND isDone = 0 AND eventTimestamp >= :now " +
            "ORDER BY eventTimestamp ASC"
    )
    fun observeUpcoming(now: Long): Flow<List<ReminderEvent>>

    /** Plain notes (no alarm), newest first. */
    @Query("SELECT * FROM internal_events WHERE alarmTimestamp = 0 ORDER BY createdAt DESC")
    fun observeNotes(): Flow<List<ReminderEvent>>

    /** Events inside [start, end) for the Calendar tab. */
    @Query(
        "SELECT * FROM internal_events " +
            "WHERE eventTimestamp >= :start AND eventTimestamp < :end " +
            "ORDER BY eventTimestamp ASC"
    )
    fun observeBetween(start: Long, end: Long): Flow<List<ReminderEvent>>

    /** Search bar: title, details and category. */
    @Query(
        "SELECT * FROM internal_events " +
            "WHERE title LIKE '%' || :query || '%' " +
            "OR details LIKE '%' || :query || '%' " +
            "OR category LIKE '%' || :query || '%' " +
            "ORDER BY eventTimestamp DESC"
    )
    fun search(query: String): Flow<List<ReminderEvent>>

    // ---- One-shot reads / writes ----

    @Query("SELECT * FROM internal_events WHERE id = :id")
    suspend fun getById(id: Long): ReminderEvent?

    /** Used to re-arm alarms after reboot. */
    @Query("SELECT * FROM internal_events WHERE alarmTimestamp > :now AND isDone = 0")
    suspend fun getPendingAlarms(now: Long): List<ReminderEvent>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: ReminderEvent): Long

    @Update
    suspend fun update(event: ReminderEvent)

    @Delete
    suspend fun delete(event: ReminderEvent)

    @Query("DELETE FROM internal_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE internal_events SET isDone = :done WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean)
}
