package com.widjett.app.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.widjett.app.data.WidJettApp
import com.widjett.app.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_FIRE_ALARM    = "com.widjett.app.FIRE_ALARM"
        const val ACTION_DISMISS_ALARM = "com.widjett.app.DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM  = "com.widjett.app.SNOOZE_ALARM"
        const val ACTION_DISMISS_TIMER = "com.widjett.app.DISMISS_TIMER"
        const val ACTION_TIMER_DONE    = "com.widjett.app.TIMER_DONE"
        const val ACTION_PAUSE_TIMER   = "com.widjett.app.PAUSE_TIMER"
        const val ACTION_RESUME_TIMER  = "com.widjett.app.RESUME_TIMER"
        const val ACTION_RESET_TIMER   = "com.widjett.app.RESET_TIMER"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        when (intent.action) {
            ACTION_FIRE_ALARM -> {
                val alarmId     = intent.getStringExtra("alarm_id") ?: return
                val label       = intent.getStringExtra("alarm_label") ?: ""
                val ringtoneUri = intent.getStringExtra("ringtone_uri")
                val snoozeMins  = intent.getIntExtra("snooze_minutes", 5)
                val snoozeCount = intent.getIntExtra("snooze_count", 3)

                val serviceIntent = Intent(context, AlarmService::class.java).apply {
                    this.action = AlarmService.ACTION_START
                    putExtra("alarm_id", alarmId)
                    putExtra("alarm_label", label)
                    putExtra("ringtone_uri", ringtoneUri)
                    putExtra("snooze_minutes", snoozeMins)
                    putExtra("snooze_count", snoozeCount)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }

                // Re-schedule repeating alarms — must be done after firing
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db     = WidJettApp.database
                        val alarms = db.alarmDao().getAll()
                        // Only reschedule active, non-deleted repeating alarms (days != 0)
                        val toReschedule = alarms.filter { it.days != 0 && it.enabled && !it.deleted }
                        if (toReschedule.isNotEmpty()) {
                            AlarmScheduler.scheduleAlarms(context, toReschedule)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }

            ACTION_DISMISS_ALARM -> {
                val alarmId = intent.getStringExtra("alarm_id") ?: return
                val serviceIntent = Intent(context, AlarmService::class.java).apply {
                    this.action = AlarmService.ACTION_STOP
                }
                context.startService(serviceIntent)
                nm.cancel(alarmId.hashCode())
            }

            ACTION_SNOOZE_ALARM -> {
                val alarmId       = intent.getStringExtra("alarm_id") ?: return
                val label         = intent.getStringExtra("alarm_label") ?: ""
                val ringtoneUri   = intent.getStringExtra("ringtone_uri")
                val snoozeMinutes = intent.getIntExtra("snooze_minutes", 5)
                val snoozeCount   = intent.getIntExtra("snooze_count", 3)

                val serviceIntent = Intent(context, AlarmService::class.java).apply {
                    this.action = AlarmService.ACTION_STOP
                }
                context.startService(serviceIntent)
                nm.cancel(alarmId.hashCode())

                if (snoozeCount > 0) {
                    AlarmScheduler.scheduleSnooze(
                        context,
                        alarmId,
                        label,
                        ringtoneUri,
                        snoozeMinutes,
                        snoozeCount - 1
                    )
                }
            }

            ACTION_TIMER_DONE -> {
                TimerManager.onTimerExpired(context)
            }

            ACTION_PAUSE_TIMER -> {
                TimerManager.pause(context)
            }

            ACTION_RESUME_TIMER -> {
                TimerManager.resume(context)
            }

            ACTION_RESET_TIMER -> {
                TimerManager.reset(context)
            }

            ACTION_DISMISS_TIMER -> {
                TimerManager.dismiss(context)
            }
        }
    }
}
