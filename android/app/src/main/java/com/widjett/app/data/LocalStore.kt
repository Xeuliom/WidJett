package com.widjett.app.data

import androidx.room.*
import com.widjett.app.data.models.*
import kotlinx.coroutines.flow.Flow

// ─── DAOs ──────────────────────────────────────────────────────────────────────

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos WHERE deleted = 0 ORDER BY done ASC, updatedAt DESC")
    fun observeAll(): Flow<List<Todo>>

    @Query("SELECT * FROM todos")
    suspend fun getAll(): List<Todo>

    @Upsert
    suspend fun upsert(todo: Todo)

    @Upsert
    suspend fun upsertAll(todos: List<Todo>)

    @Delete
    suspend fun delete(todo: Todo)

    @Query("DELETE FROM todos WHERE uuid = :uuid")
    suspend fun deleteById(uuid: String)
}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms WHERE deleted = 0 ORDER BY hour ASC, minute ASC")
    fun observeAll(): Flow<List<AlarmItem>>

    @Query("SELECT * FROM alarms")
    suspend fun getAll(): List<AlarmItem>

    @Upsert
    suspend fun upsert(alarm: AlarmItem)

    @Upsert
    suspend fun upsertAll(alarms: List<AlarmItem>)

    @Delete
    suspend fun delete(alarm: AlarmItem)
}

@Dao
interface CalendarDao {
    @Query("SELECT * FROM calendar_events")
    fun observeAll(): Flow<List<CalendarEvent>>

    @Query("SELECT * FROM calendar_events")
    suspend fun getAll(): List<CalendarEvent>

    @Query("SELECT * FROM calendar_events WHERE dateKey = :key")
    suspend fun getByDate(key: String): CalendarEvent?

    @Upsert
    suspend fun upsert(event: CalendarEvent)

    @Upsert
    suspend fun upsertAll(events: List<CalendarEvent>)

    @Query("DELETE FROM calendar_events WHERE dateKey = :key")
    suspend fun deleteByDate(key: String)
}

@Dao
interface ClipboardDao {
    @Query("SELECT * FROM clipboard_entries ORDER BY timestamp DESC LIMIT 2000")
    fun observeAll(): Flow<List<ClipboardEntry>>

    @Query("SELECT * FROM clipboard_entries ORDER BY timestamp DESC LIMIT 2000")
    suspend fun getAll(): List<ClipboardEntry>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: ClipboardEntry)

    @Query("DELETE FROM clipboard_entries WHERE id NOT IN (SELECT MIN(id) FROM clipboard_entries GROUP BY text)")
    suspend fun removeDuplicates()

    @Query("DELETE FROM clipboard_entries WHERE text = :text")
    suspend fun deleteByText(text: String)

    @Query("DELETE FROM clipboard_entries")
    suspend fun clearAll()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<Note>>

    @Query("SELECT * FROM notes")
    suspend fun getAll(): List<Note>

    @Upsert
    suspend fun upsert(note: Note)

    @Delete
    suspend fun delete(note: Note)
}

// ─── Database ──────────────────────────────────────────────────────────────────

val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notes ADD COLUMN dueDate TEXT DEFAULT NULL")
    }
}

@Database(
    entities = [Todo::class, AlarmItem::class, CalendarEvent::class, ClipboardEntry::class, Note::class],
    version = 8,
    exportSchema = false
)
abstract class WidJettDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
    abstract fun alarmDao(): AlarmDao
    abstract fun calendarDao(): CalendarDao
    abstract fun clipboardDao(): ClipboardDao
    abstract fun noteDao(): NoteDao
}
