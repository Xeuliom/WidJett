package com.widjett.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.widjett.app.data.models.AlarmItem
import java.util.Calendar

object AlarmScheduler {

    /**
     * Reschedules all alarms. Cancels all existing scheduled alarms for these items,
     * then schedules the ones that are enabled.
     */
    fun scheduleAlarms(context: Context, alarms: List<AlarmItem>) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        
        // Android 14+ exact alarm permission check
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!am.canScheduleExactAlarms()) {
                // If permission is denied, we can't schedule exact alarms.
                // In a production app, we should prompt the user to enable it.
                return
            }
        }

        for (alarm in alarms) {
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_FIRE_ALARM
                putExtra("alarm_id", alarm.id)
                putExtra("alarm_label", alarm.label)
                putExtra("ringtone_uri", alarm.ringtoneUri)
                putExtra("snooze_minutes", alarm.snoozeMinutes)
                putExtra("snooze_count", alarm.snoozeCount)
            }
            
            val pi = PendingIntent.getBroadcast(
                context,
                alarm.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Always cancel first to avoid duplicates/stale intents
            am.cancel(pi)

            if (!alarm.enabled) continue

            val triggerTimeMs = calculateNextTriggerMs(alarm)
            if (triggerTimeMs > System.currentTimeMillis()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTimeMs, pi)
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, triggerTimeMs, pi)
                }
            }
        }
    }

    /**
     * Schedules a one-time snooze alarm after the specified snoozeMinutes delay.
     */
    fun scheduleSnooze(
        context: Context,
        alarmId: String,
        label: String,
        ringtoneUri: String?,
        snoozeMinutes: Int,
        snoozeCountRemaining: Int = 1
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE_ALARM
            putExtra("alarm_id", alarmId)
            putExtra("alarm_label", label)
            putExtra("ringtone_uri", ringtoneUri)
            putExtra("snooze_minutes", snoozeMinutes)
            putExtra("snooze_count", snoozeCountRemaining)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            alarmId.hashCode() + 1000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerTimeMs = System.currentTimeMillis() + (snoozeMinutes * 60 * 1000L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTimeMs, pi)
        } else {
            am.setExact(AlarmManager.RTC_WAKEUP, triggerTimeMs, pi)
        }
    }

    private fun calculateNextTriggerMs(alarm: AlarmItem): Long {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // If it's a one-off alarm
        if (alarm.days == 0) {
            if (next.before(now)) {
                next.add(Calendar.DAY_OF_YEAR, 1)
            }
            return next.timeInMillis
        }

        // Repeating alarm: find the next day that is enabled
        // alarm.days is a bitmask where bit 0 is Mon, bit 6 is Sun.
        // Calendar.DAY_OF_WEEK: Sun=1, Mon=2 ... Sat=7
        // So let's map Calendar.DAY_OF_WEEK to our bit index (0..6)
        
        var addedDays = 0
        while (addedDays < 8) {
            if (addedDays > 0) {
                next.add(Calendar.DAY_OF_YEAR, 1)
            }
            
            val calDay = next.get(Calendar.DAY_OF_WEEK)
            val bitIndex = if (calDay == Calendar.SUNDAY) 6 else calDay - 2
            
            val isEnabledOnDay = (alarm.days and (1 shl bitIndex)) != 0
            
            if (isEnabledOnDay) {
                if (next.after(now)) {
                    return next.timeInMillis
                }
            }
            addedDays++
        }

        return next.timeInMillis // Fallback (shouldn't happen if days > 0)
    }
}
