package com.widjett.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.widjett.app.data.WidJettApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Re-schedule all alarms on device boot
            val db = WidJettApp.database
            CoroutineScope(Dispatchers.IO).launch {
                val alarms = db.alarmDao().getAll().filter { !it.deleted }
                AlarmScheduler.scheduleAlarms(context, alarms)
            }

            // Restore any active timer
            TimerManager.ensureInitialized(context)
        }
    }
}
