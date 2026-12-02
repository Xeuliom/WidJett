package com.widjett.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room

class WidJettApp : Application() {

    override fun onCreate() {
        super.onCreate()
        getDatabase(this)

        // Schedule background sync (15-min Wi-Fi periodic job)
        SyncWorker.schedule(this)

        // Schedule daily reminders (runs at 9 AM every day)
        com.widjett.app.notifications.DailyReminderWorker.schedule(this)

        // Initialize Notification Channels
        com.widjett.app.notifications.NotificationHelper.createChannels(this)

        // Initialize Timer Manager
        com.widjett.app.alarm.TimerManager.ensureInitialized(this)
    }

    companion object {
        @Volatile
        private var _database: WidJettDatabase? = null

        val database: WidJettDatabase
            get() = _database ?: throw IllegalStateException("WidJettApp database is not initialized")

        fun getDatabase(context: Context): WidJettDatabase {
            return _database ?: synchronized(this) {
                _database ?: Room.databaseBuilder(
                    context.applicationContext,
                    WidJettDatabase::class.java,
                    "widjett.db"
                ).addMigrations(MIGRATION_7_8)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { _database = it }
            }
        }
    }
}
