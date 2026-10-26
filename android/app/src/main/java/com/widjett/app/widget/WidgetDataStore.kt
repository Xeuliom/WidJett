package com.widjett.app.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.widjett.app.data.models.PrayerTime
import com.widjett.app.data.models.Todo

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
        // Only keep the top 3 pending todos for the widget
        val pendingTodos = todos.filter { !it.done }.take(3).map { 
            mapOf("title" to it.title, "done" to it.done) 
        }

        val prayerData = prayers.map {
            mapOf("name" to it.name, "time" to (it.time?.toString() ?: "--:--"))
        }

        context.widgetDataStore.edit { prefs ->
            prefs[TODOS_KEY]   = gson.toJson(pendingTodos)
            prefs[PRAYER_KEY]  = gson.toJson(prayerData)
            if (hijriDate.isNotBlank()) {
                prefs[HIJRI_KEY] = hijriDate
            }
            prefs[SYNC_TS_KEY] = lastSyncTs.toString()
        }
    }
}
