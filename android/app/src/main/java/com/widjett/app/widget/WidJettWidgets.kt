package com.widjett.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.*
import androidx.glance.unit.ColorProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.*
import androidx.glance.text.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.widjett.app.MainActivity
import com.widjett.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// ─── Shared Theme ─────────────────────────────────────────────────────────────
private val DeepBg = ColorProvider(Color(0xFF0A0A18))
private val SurfaceInput = ColorProvider(Color(0xFF14141F))
private val TextPrimary = ColorProvider(Color.White)
private val TextDim = ColorProvider(Color(0xFFA0A0B0))
private val AccentViolet = ColorProvider(Color(0xFF9D8DF5))

// ─── Receiver ─────────────────────────────────────────────────────────────────

class WidJettGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoGlanceWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.widjett.app.UPDATE_WIDGETS") {
            val pending = (this as android.content.BroadcastReceiver).goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    TodoGlanceWidget().updateAll(context)
                    PrayerGlanceWidget().updateAll(context)
                    SyncStatusGlanceWidget().updateAll(context)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pending?.finish()
                }
            }
        }
    }
}

class PrayerGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PrayerGlanceWidget()
}

class SyncStatusGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SyncStatusGlanceWidget()
}

// ─── Todo Widget ──────────────────────────────────────────────────────────────

class TodoGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val todosJson = prefs[WidgetDataStore.TODOS_KEY] ?: "[]"
            
            val type = object : TypeToken<List<Map<String, Any>>>() {}.type
            val todos: List<Map<String, Any>> = Gson().fromJson(todosJson, type)

            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .padding(12.dp)
            ) {
                // Header
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📝 TO-DO",
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    Image(
                        provider = ImageProvider(android.R.drawable.ic_input_add),
                        contentDescription = "Add",
                        modifier = GlanceModifier.size(20.dp).clickable(
                            actionStartActivity(
                                Intent(context, MainActivity::class.java).apply {
                                    putExtra("navigate", "todo")
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                            )
                        )
                    )
                }

                if (todos.isEmpty()) {
                    Box(
                        modifier = GlanceModifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("All done! 🎉", style = TextStyle(color = TextDim, fontSize = 14.sp))
                    }
                } else {
                    todos.forEach { t ->
                        val title = t["title"] as? String ?: ""
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(SurfaceInput)
                                .clickable(actionStartActivity(
                                    Intent(context, MainActivity::class.java).apply {
                                        putExtra("navigate", "todo")
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                )),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(GlanceModifier.width(8.dp))
                            Box(
                                modifier = GlanceModifier.size(12.dp).background(AccentViolet)
                            ) {}
                            Spacer(GlanceModifier.width(8.dp))
                            Text(
                                text = title,
                                style = TextStyle(color = TextPrimary, fontSize = 14.sp),
                                maxLines = 1,
                                modifier = GlanceModifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ─── Prayer Widget ────────────────────────────────────────────────────────────

class PrayerGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val prayerJson = prefs[WidgetDataStore.PRAYER_KEY] ?: "[]"
            val hijriDate  = prefs[WidgetDataStore.HIJRI_KEY] ?: ""
            
            val type = object : TypeToken<List<Map<String, String>>>() {}.type
            val prayers: List<Map<String, String>> = Gson().fromJson(prayerJson, type)

            // Find next prayer based on time
            val cal = Calendar.getInstance()
            val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            
            var nextPrayerName = "Tomorrow"
            var nextPrayerTime = "--:--"
            
            for (p in prayers) {
                val t = p["time"] ?: "00:00"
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

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .clickable(actionStartActivity(
                        Intent(context, MainActivity::class.java).apply {
                            putExtra("navigate", "prayer")
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    )),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (hijriDate.isNotBlank()) {
                        Text(
                            text = "☪ $hijriDate",
                            style = TextStyle(color = ColorProvider(Color(0xFF10B981)), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        )
                        Spacer(GlanceModifier.height(3.dp))
                    }
                    Text(
                        text = nextPrayerName.uppercase(),
                        style = TextStyle(color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        text = nextPrayerTime,
                        style = TextStyle(color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

// ─── Sync Status Widget ───────────────────────────────────────────────────────

class SyncStatusGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val syncTsStr = prefs[WidgetDataStore.SYNC_TS_KEY] ?: "0"
            val syncTs = syncTsStr.toLongOrNull() ?: 0L

            val isOnline = System.currentTimeMillis() - syncTs < 60_000 * 5 // 5 mins
            val dotColor = if (isOnline) ColorProvider(Color(0xFF22C55E)) else ColorProvider(Color(0xFFEF4444))
            
            val timeStr = if (syncTs > 0) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(syncTs))
            } else "--:--"

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(DeepBg)
                    .clickable(actionStartActivity(
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    )),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = GlanceModifier.size(8.dp).background(dotColor)) {}
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = timeStr,
                        style = TextStyle(color = TextDim, fontSize = 12.sp)
                    )
                }
            }
        }
    }
}
