package com.widjett.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.widjett.app.MainActivity
import com.widjett.app.data.SyncWorker
import com.widjett.app.data.WidJettApp
import com.widjett.app.data.models.AlarmItem
import com.widjett.app.data.models.CalendarEvent
import com.widjett.app.data.models.Note
import com.widjett.app.data.models.Todo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.*

// ─── Shared Theme ─────────────────────────────────────────────────────────────
private val DeepBg       = ColorProvider(Color(0xFF0E0E18))
private val SurfaceCard  = ColorProvider(Color(0xFF191928))
private val PillVioletBg = ColorProvider(Color(0xFF2C2550))
private val PillTealBg   = ColorProvider(Color(0xFF16322C))
private val TextPrimary  = ColorProvider(Color(0xFFEEEEF8))
private val TextDim      = ColorProvider(Color(0xFFA0A0B8))
private val AccentViolet = ColorProvider(Color(0xFF9D8DF5))
private val AccentTeal   = ColorProvider(Color(0xFF5DD6B5))
private val AccentEmerald = ColorProvider(Color(0xFF10B981))

private object WidgetParams {
    val TODO_UUID = ActionParameters.Key<String>("todo_uuid")
}

private fun stableId(str: String): Long =
    (str.hashCode().toLong() shl 32) or (str.reversed().hashCode().toLong() and 0xFFFFFFFFL)

private fun parseColorOrDefault(hex: String?, fallback: Color = Color(0xFF191928)): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        val clean = hex.trimStart('#')
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> fallback
        }
    }.getOrDefault(fallback)
}

private fun openMainAppIntent(context: Context, route: String? = null): Intent =
    Intent(context, MainActivity::class.java).apply {
        if (!route.isNullOrBlank()) putExtra("navigate", route)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

// ─── Receivers ────────────────────────────────────────────────────────────────

class WidJettGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoGlanceWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.widjett.app.UPDATE_WIDGETS") {
            val pending = (this as android.content.BroadcastReceiver).goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    WidgetUpdater.refreshAll(context)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pending?.finish()
                }
            }
        }
    }
}

class NotesGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesGlanceWidget()
}

class AgendaGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaGlanceWidget()
}

class PrayerGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PrayerGlanceWidget()
}

class SyncStatusGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SyncStatusGlanceWidget()
}

// ─── Interactive Action Callbacks ─────────────────────────────────────────────

class ToggleTodoAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val uuid = parameters[WidgetParams.TODO_UUID] ?: return
        withContext(Dispatchers.IO) {
            val db = WidJettApp.getDatabase(context)
            val existing = db.todoDao().getAll().firstOrNull { it.uuid == uuid }
            if (existing != null) {
                db.todoDao().upsert(
                    existing.copy(
                        done = !existing.done,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
        WidgetUpdater.refreshAll(context)
        SyncWorker.runOnce(context)
    }
}

class TriggerSyncAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        SyncWorker.runOnce(context)
        WidgetUpdater.refreshAll(context)
    }
}

class RefreshWidgetsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        WidgetUpdater.refreshAll(context)
    }
}

// ─── 1. To-Do List Widget ─────────────────────────────────────────────────────

class TodoGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = WidJettApp.getDatabase(context)
        val initialTodos = withContext(Dispatchers.IO) {
            db.todoDao().getAll().filter { !it.deleted }
        }
        val initialNotes = withContext(Dispatchers.IO) {
            db.noteDao().getAll().filter { !it.deleted }
        }

        provideContent {
            val allTodos by db.todoDao().observeAll().collectAsState(initial = initialTodos)
            val allNotes by db.noteDao().observeAll().collectAsState(initial = initialNotes)

            val pendingTodos = allTodos.filter { !it.deleted && !it.done }
            val noteTitles = allNotes.associate { it.id to it.title }

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .cornerRadius(20.dp)
                    .padding(12.dp)
            ) {
                // Header
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (pendingTodos.isEmpty()) "📝 TO-DO" else "📝 TO-DO (${pendingTodos.size})",
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.clickable(
                            actionStartActivity(openMainAppIntent(context, "todo"))
                        )
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .background(PillVioletBg)
                            .cornerRadius(10.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createTodoIntent(context))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ Add",
                            style = TextStyle(color = AccentViolet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }

                if (pendingTodos.isEmpty()) {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .background(SurfaceCard)
                            .cornerRadius(12.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createTodoIntent(context))),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "All done! 🎉",
                                style = TextStyle(color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            )
                            Spacer(GlanceModifier.height(2.dp))
                            Text(
                                text = "Tap here to add a to-do",
                                style = TextStyle(color = TextDim, fontSize = 11.sp)
                            )
                        }
                    }
                } else {
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        items(pendingTodos, itemId = { stableId(it.uuid) }) { todo ->
                            val groupLabel = todo.noteId?.let { noteTitles[it] }?.takeIf { it.isNotBlank() }
                            Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                Row(
                                    modifier = GlanceModifier
                                        .fillMaxWidth()
                                        .background(SurfaceCard)
                                        .cornerRadius(12.dp)
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .clickable(
                                            actionRunCallback<ToggleTodoAction>(
                                                actionParametersOf(WidgetParams.TODO_UUID to todo.uuid)
                                            )
                                        ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = GlanceModifier
                                            .size(18.dp)
                                            .background(PillVioletBg)
                                            .cornerRadius(5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "",
                                            style = TextStyle(color = AccentViolet, fontSize = 11.sp)
                                        )
                                    }
                                    Spacer(GlanceModifier.width(10.dp))
                                    Column(modifier = GlanceModifier.defaultWeight()) {
                                        Text(
                                            text = todo.title,
                                            style = TextStyle(color = TextPrimary, fontSize = 13.sp),
                                            maxLines = 2
                                        )
                                        if (!groupLabel.isNullOrBlank()) {
                                            Text(
                                                text = groupLabel,
                                                style = TextStyle(color = AccentViolet, fontSize = 10.sp),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─── 2. Quick Notes Widget ────────────────────────────────────────────────────

class NotesGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = WidJettApp.getDatabase(context)
        val initialNotes = withContext(Dispatchers.IO) {
            db.noteDao().getAll().filter { !it.deleted && !it.isTaskGroup }
        }

        provideContent {
            val allNotes by db.noteDao().observeAll().collectAsState(initial = initialNotes)
            val notes = allNotes
                .filter { !it.deleted && !it.isTaskGroup }
                .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updatedAt })

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .cornerRadius(20.dp)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (notes.isEmpty()) "📒 NOTES" else "📒 NOTES (${notes.size})",
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.clickable(
                            actionStartActivity(openMainAppIntent(context, "notes"))
                        )
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .background(PillTealBg)
                            .cornerRadius(10.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createNoteIntent(context))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+ Write",
                            style = TextStyle(color = AccentTeal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }

                if (notes.isEmpty()) {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .background(SurfaceCard)
                            .cornerRadius(12.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createNoteIntent(context))),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "No notes yet",
                                style = TextStyle(color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            )
                            Spacer(GlanceModifier.height(2.dp))
                            Text(
                                text = "Tap + Write to type a quick note",
                                style = TextStyle(color = TextDim, fontSize = 11.sp)
                            )
                        }
                    }
                } else {
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        items(notes, itemId = { stableId(it.id) }) { note ->
                            val cardColor = ColorProvider(parseColorOrDefault(note.color, Color(0xFF191928)))
                            val displayTitle = when {
                                note.title.isNotBlank() -> (if (note.pinned) "📌 " else "") + note.title
                                note.body.isNotBlank()  -> (if (note.pinned) "📌 " else "") + note.body.lineSequence().firstOrNull().orEmpty()
                                else -> "(empty note)"
                            }
                            val displayBody = if (note.title.isNotBlank()) note.body.trim() else {
                                note.body.lineSequence().drop(1).joinToString(" ").trim()
                            }

                            Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                Column(
                                    modifier = GlanceModifier
                                        .fillMaxWidth()
                                        .background(cardColor)
                                        .cornerRadius(12.dp)
                                        .padding(10.dp)
                                        .clickable(
                                            actionStartActivity(
                                                QuickEntryActivity.createNoteIntent(context, note.id)
                                            )
                                        )
                                ) {
                                    Text(
                                        text = displayTitle,
                                        style = TextStyle(color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                        maxLines = 1
                                    )
                                    if (displayBody.isNotBlank()) {
                                        Spacer(GlanceModifier.height(2.dp))
                                        Text(
                                            text = displayBody,
                                            style = TextStyle(color = TextDim, fontSize = 11.sp),
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─── 3. Daily Agenda Widget ───────────────────────────────────────────────────

class AgendaGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val db = WidJettApp.getDatabase(context)
        val initTodos  = withContext(Dispatchers.IO) { db.todoDao().getAll().filter { !it.deleted } }
        val initEvents = withContext(Dispatchers.IO) { db.calendarDao().getAll() }
        val initAlarms = withContext(Dispatchers.IO) { db.alarmDao().getAll().filter { !it.deleted } }

        provideContent {
            val todos  by db.todoDao().observeAll().collectAsState(initial = initTodos)
            val events by db.calendarDao().observeAll().collectAsState(initial = initEvents)
            val alarms by db.alarmDao().observeAll().collectAsState(initial = initAlarms)

            val todayKey = LocalDate.now().toString()
            val dateLabel = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
            val todayEvent = events.firstOrNull { it.dateKey == todayKey }?.text?.trim().orEmpty()
            val pending = todos.filter { !it.deleted && !it.done }
            val nextAlarm = alarms.filter { !it.deleted && it.enabled }.firstOrNull()
            val alarmStr = nextAlarm?.let { String.format(Locale.getDefault(), "%02d:%02d", it.hour, it.minute) } ?: "None"

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .cornerRadius(20.dp)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📅 $dateLabel",
                        style = TextStyle(color = AccentViolet, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        modifier = GlanceModifier.clickable(
                            actionStartActivity(openMainAppIntent(context, "calendar"))
                        )
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .background(PillVioletBg)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createTodoIntent(context)))
                    ) {
                        Text("+ Todo", style = TextStyle(color = AccentViolet, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(5.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(PillTealBg)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .clickable(actionStartActivity(QuickEntryActivity.createNoteIntent(context)))
                    ) {
                        Text("+ Note", style = TextStyle(color = AccentTeal, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                    }
                }

                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(SurfaceCard)
                        .cornerRadius(12.dp)
                        .padding(10.dp)
                        .clickable(actionStartActivity(openMainAppIntent(context, "calendar")))
                ) {
                    Text(
                        text = if (todayEvent.isNotBlank()) todayEvent else "No calendar event today",
                        style = TextStyle(
                            color = if (todayEvent.isNotBlank()) TextPrimary else TextDim,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 2
                    )
                }

                Spacer(GlanceModifier.height(6.dp))

                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    Column(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .background(SurfaceCard)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .clickable(actionStartActivity(openMainAppIntent(context, "todo")))
                    ) {
                        Text(
                            text = "${pending.size} tasks left",
                            style = TextStyle(color = AccentTeal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = pending.firstOrNull()?.title ?: "All caught up",
                            style = TextStyle(color = TextDim, fontSize = 11.sp),
                            maxLines = 1
                        )
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    Column(
                        modifier = GlanceModifier
                            .background(SurfaceCard)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .clickable(actionStartActivity(openMainAppIntent(context, "timer")))
                    ) {
                        Text(
                            text = "⏰ Alarm",
                            style = TextStyle(color = TextDim, fontSize = 10.sp)
                        )
                        Text(
                            text = alarmStr,
                            style = TextStyle(color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

// ─── 4. Prayer Times Widget ───────────────────────────────────────────────────

class PrayerGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialPrefs = withContext(Dispatchers.IO) {
            runCatching { context.widgetDataStore.data.first() }.getOrElse { emptyPreferences() }
        }
        val (fallbackPrayers, fallbackHijri) = withContext(Dispatchers.IO) {
            WidgetDataStore.loadFallbackPrayerInfo(context)
        }

        provideContent {
            val prefs by context.widgetDataStore.data.collectAsState(initial = initialPrefs)
            val prayerJson = prefs[WidgetDataStore.PRAYER_KEY]
            val hijriDate = (prefs[WidgetDataStore.HIJRI_KEY] ?: "").ifBlank { fallbackHijri }

            val type = object : TypeToken<List<Map<String, String>>>() {}.type
            val parsedPrayers: List<Map<String, String>> = runCatching {
                if (!prayerJson.isNullOrBlank()) {
                    Gson().fromJson<List<Map<String, String>>>(prayerJson, type)
                } else emptyList()
            }.getOrDefault(emptyList())

            val prayers = parsedPrayers.ifEmpty { fallbackPrayers }

            val cal = Calendar.getInstance()
            val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

            var nextPrayerName = "Open App"
            var nextPrayerTime = "--:--"

            for (p in prayers) {
                val t = p["time"] ?: ""
                val pts = t.split(":")
                if (pts.size == 2) {
                    val pMin = (pts[0].toIntOrNull() ?: 0) * 60 + (pts[1].toIntOrNull() ?: 0)
                    if (pMin > nowMin) {
                        nextPrayerName = p["name"] ?: ""
                        nextPrayerTime = t
                        break
                    }
                }
            }

            if (nextPrayerTime == "--:--" && prayers.isNotEmpty()) {
                val fajr = prayers.first()
                nextPrayerName = "${(fajr["name"] ?: "Fajr")} (TMR)"
                nextPrayerTime = fajr["time"] ?: "--:--"
            }

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .cornerRadius(20.dp)
                    .padding(12.dp)
                    .clickable(actionStartActivity(openMainAppIntent(context, "prayer"))),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (hijriDate.isNotBlank()) {
                        Text(
                            text = "☪ $hijriDate",
                            style = TextStyle(color = AccentEmerald, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                        Spacer(GlanceModifier.height(3.dp))
                    }
                    Text(
                        text = nextPrayerName.uppercase(),
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = nextPrayerTime,
                        style = TextStyle(color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = "↻ Refresh",
                        style = TextStyle(color = TextDim, fontSize = 10.sp),
                        modifier = GlanceModifier.clickable(actionRunCallback<RefreshWidgetsAction>())
                    )
                }
            }
        }
    }
}

// ─── 5. Sync & Quick Actions Bar Widget ───────────────────────────────────────

class SyncStatusGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialPrefs = withContext(Dispatchers.IO) {
            runCatching { context.widgetDataStore.data.first() }.getOrElse { emptyPreferences() }
        }

        provideContent {
            val prefs by context.widgetDataStore.data.collectAsState(initial = initialPrefs)
            val syncPrefs = context.getSharedPreferences("widjett_sync", Context.MODE_PRIVATE)
            val isPaired = !(syncPrefs.getString("ip", "").isNullOrBlank()) &&
                !(syncPrefs.getString("token", "").isNullOrBlank())
            val prefsTs = syncPrefs.getLong("last_sync_ts", 0L)
            val dsTs = (prefs[WidgetDataStore.SYNC_TS_KEY] ?: "0").toLongOrNull() ?: 0L
            val syncTs = maxOf(prefsTs, dsTs)

            val recentSync = isPaired && (System.currentTimeMillis() - syncTs < 60_000L * 10L)
            val dotColor = when {
                !isPaired  -> ColorProvider(Color(0xFFEF4444))
                recentSync -> ColorProvider(Color(0xFF22C55E))
                else       -> ColorProvider(Color(0xFFF59E0B))
            }

            val statusText = when {
                !isPaired  -> "Not paired"
                syncTs > 0 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(syncTs))
                else       -> "Paired"
            }

            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .cornerRadius(18.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(
                            if (isPaired) actionRunCallback<TriggerSyncAction>()
                            else actionStartActivity(openMainAppIntent(context, "pair"))
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(9.dp)
                            .background(dotColor)
                            .cornerRadius(5.dp)
                    ) {}
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = if (isPaired) "↻ $statusText" else statusText,
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }

                Box(
                    modifier = GlanceModifier
                        .background(PillVioletBg)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable(actionStartActivity(QuickEntryActivity.createTodoIntent(context)))
                ) {
                    Text(
                        text = "+ To-Do",
                        style = TextStyle(color = AccentViolet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    )
                }

                Spacer(GlanceModifier.width(6.dp))

                Box(
                    modifier = GlanceModifier
                        .background(PillTealBg)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clickable(actionStartActivity(QuickEntryActivity.createNoteIntent(context)))
                ) {
                    Text(
                        text = "+ Note",
                        style = TextStyle(color = AccentTeal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}
