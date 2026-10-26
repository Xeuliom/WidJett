package com.widjett.app.data

import android.app.Application
import androidx.room.Room

class WidJettApp : Application() {

    override fun onCreate() {
        super.onCreate()
        _database = Room.databaseBuilder(
            applicationContext,
            WidJettDatabase::class.java,
            "widjett.db"
        ).addMigrations(MIGRATION_7_8)
         .fallbackToDestructiveMigration()
         .build()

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
        private lateinit var _database: WidJettDatabase
        val database: WidJettDatabase get() = _database
    }
}
