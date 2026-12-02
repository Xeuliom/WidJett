package com.widjett.app.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.glance.appwidget.updateAll
import com.google.gson.Gson
import com.widjett.app.data.models.PrayerTime
import com.widjett.app.data.models.Todo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

val Context.widgetDataStore: DataStore<Preferences> by preferencesDataStore(name = "widget_prefs")

object WidgetDataStore {
    val TODOS_KEY   = stringPreferencesKey("widget_todos")
    val PRAYER_KEY  = stringPreferencesKey("widget_prayer")
    val HIJRI_KEY   = stringPreferencesKey("widget_hijri")
    val SYNC_TS_KEY = stringPreferencesKey("widget_sync_ts")

    private val gson = Gson()

    suspend fun updateWidgetData(
        context: Context,
        todos: List<Todo>,
        prayers: List<PrayerTime>,
        lastSyncTs: Long,
        hijriDate: String = ""
    ) {
        val pendingTodos = todos.filter { !it.deleted && !it.done }.take(8).map {
            mapOf("title" to it.title, "done" to it.done)
        }

        val prayerData = prayers.map {
            mapOf("name" to it.name, "time" to (it.time?.toString() ?: "--:--"))
        }

        context.widgetDataStore.edit { prefs ->
            prefs[TODOS_KEY] = gson.toJson(pendingTodos)
            if (prayerData.isNotEmpty()) {
                prefs[PRAYER_KEY] = gson.toJson(prayerData)
            }
            if (hijriDate.isNotBlank()) {
                prefs[HIJRI_KEY] = hijriDate
            }
            if (lastSyncTs > 0L) {
                prefs[SYNC_TS_KEY] = lastSyncTs.toString()
            }
        }
    }

    /** Fallback reader for cached prayer times when DataStore has not yet been populated. */
    fun loadFallbackPrayerInfo(context: Context): Pair<List<Map<String, String>>, String> {
        val vmPrefs = context.getSharedPreferences("widjett_vm", Context.MODE_PRIVATE)
        var hijri = vmPrefs.getString("cached_hijri_date", "") ?: ""
        val prayers = mutableListOf<Map<String, String>>()
        try {
            val cacheStr = vmPrefs.getString("prayer_cache", null) ?: return Pair(prayers, hijri)
            val cacheObj = JSONObject(cacheStr)
            val now = LocalDate.now()
            val mStr = String.format("%02d", now.monthValue)
            val dStr = String.format("%02d", now.dayOfMonth)
            if (cacheObj.optString("month") == mStr) {
                val dataArr = cacheObj.getJSONArray("data")
                for (i in 0 until dataArr.length()) {
                    val dayItem = dataArr.getJSONObject(i)
                    val dayStr = dayItem.optJSONObject("date")?.optJSONObject("gregorian")?.optString("day")
                    if (dayStr == dStr) {
                        val hijriObj = dayItem.optJSONObject("date")?.optJSONObject("hijri")
                        if (hijriObj != null) {
                            val hDay = hijriObj.optString("day", "")
                            val hMonth = hijriObj.optJSONObject("month")?.optString("en", "") ?: ""
                            val hYear = hijriObj.optString("year", "")
                            val hDate = listOf(hDay, hMonth, hYear).filter { it.isNotBlank() }.joinToString(" ")
                            if (hDate.isNotBlank()) hijri = hDate
                        }
                        val timings = dayItem.getJSONObject("timings")
                        val names = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
                        names.forEach { name ->
                            val timeStr = timings.optString(name, "").substringBefore(" ").trim()
                            if (timeStr.isNotBlank()) {
                                prayers.add(mapOf("name" to name, "time" to timeStr))
                            }
                        }
                        break
                    }
                }
            }
        } catch (_: Exception) {
        }
        return Pair(prayers, hijri)
    }
}

object WidgetUpdater {
    suspend fun refreshAll(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        runCatching { TodoGlanceWidget().updateAll(appCtx) }
        runCatching { NotesGlanceWidget().updateAll(appCtx) }
        runCatching { AgendaGlanceWidget().updateAll(appCtx) }
        runCatching { PrayerGlanceWidget().updateAll(appCtx) }
        runCatching { SyncStatusGlanceWidget().updateAll(appCtx) }
    }
}
