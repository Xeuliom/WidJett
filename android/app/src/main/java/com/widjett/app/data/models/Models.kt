package com.widjett.app.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalTime

// ─── Todo ──────────────────────────────────────────────────────────────────────
@Entity(tableName = "todos")
data class Todo(
    @PrimaryKey val uuid: String,
    val title: String,
    val description: String = "",
    val done: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val noteId: String? = null,
    val deleted: Boolean = false
)

// ─── Alarm ─────────────────────────────────────────────────────────────────────
@Entity(tableName = "alarms")
data class AlarmItem(
    @PrimaryKey val id: String,
    val label: String = "",
    val hour: Int,
    val minute: Int,
    /** Bitmask: bit 0=Mon, bit 1=Tue … bit 6=Sun. 0 = one-shot. */
    val days: Int = 0,
    val enabled: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    val ringtoneUri: String = "",
    val ringtoneTitle: String = "Default alarm sound",
    val snoozeMinutes: Int = 5,
    val snoozeCount: Int = 3
)

// ─── Calendar Event ────────────────────────────────────────────────────────────
/** Desktop stores events as a flat map: {"2026-08-24": "event text", ...} */
@Entity(tableName = "calendar_events")
data class CalendarEvent(
    @PrimaryKey val dateKey: String,   // "YYYY-MM-DD"
    val text: String,
    val updatedAt: Long = System.currentTimeMillis()
)

// ─── Clipboard Entry ───────────────────────────────────────────────────────────
@Entity(tableName = "clipboard_entries")
data class ClipboardEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

// ─── Sync State ────────────────────────────────────────────────────────────────
/** Stored in SharedPreferences — not a Room entity */
data class SyncConfig(
    val ip: String,
    val port: Int,
    val token: String,
    val lastSyncTs: Long = 0L
) {
    val baseUrl: String get() = "http://$ip:$port"
    val isConfigured: Boolean get() = ip.isNotBlank() && token.isNotBlank()
}

// ─── Prayer Config ─────────────────────────────────────────────────────────────
data class PrayerConfig(val city: String = "London, UK")

// ─── Sync bundle from desktop ─────────────────────────────────────────────────
data class SyncBundle(
    val server_time: Double = 0.0,
    val todos: List<Map<String, Any>> = emptyList(),
    val alarms: List<Map<String, Any>> = emptyList(),
    val clipboard: List<Map<String, Any>> = emptyList(),
    val calendar: Map<String, String> = emptyMap(),
    val prayer_cfg: Map<String, String> = emptyMap(),
    val notes: Any? = null
)

// ─── Note ──────────────────────────────────────────────────────────────────────
/** Lightweight note — stored in the sync bundle as a flat list under "notes" key */
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey val id: String,
    val title:       String,
    val body:        String,
    val updatedAt:   Long = System.currentTimeMillis(),
    val deleted:     Boolean = false,
    val color:       String = "#1e1e2e",
    val isTaskGroup: Boolean = false,
    val hideInTodo:  Boolean = false,
    val pinned:      Boolean = false,
    val dueDate:     String? = null
)

// ─── Prayer Time ───────────────────────────────────────────────────────────────
data class PrayerTime(val name: String, val time: LocalTime?)
