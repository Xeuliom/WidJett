package com.widjett.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.widjett.app.MainActivity
import com.widjett.app.alarm.AlarmReceiver
import com.widjett.app.R

object NotificationHelper {

    const val CHANNEL_ALARM         = "widjett_alarm"
    const val CHANNEL_TIMER         = "widjett_timer"
    const val CHANNEL_TIMER_RUNNING = "widjett_timer_running"
    const val CHANNEL_SYNC          = "widjett_sync"

    const val NOTIF_TIMER_DONE    = 1001
    const val NOTIF_SYNC          = 1002
    const val NOTIF_TIMER_RUNNING = 1003
    // Alarm notifications use the alarm's hashCode as the ID

    /** Call once on app start — safe to call multiple times. */
    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Alarm channel — HIGH importance, system alarm sound
        NotificationChannel(
            CHANNEL_ALARM,
            "Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description         = "Alarm notifications"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
            nm.createNotificationChannel(this)
        }

        // Timer channel — HIGH importance, default sound
        NotificationChannel(
            CHANNEL_TIMER,
            "Timer",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Timer completion notifications"
            enableVibration(true)
            nm.createNotificationChannel(this)
        }

        // Active Timer channel — LOW importance, silent, persistent countdown
        NotificationChannel(
            CHANNEL_TIMER_RUNNING,
            "Active Timer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing timer countdown"
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            nm.createNotificationChannel(this)
        }

        // Sync channel — LOW importance, silent
        NotificationChannel(
            CHANNEL_SYNC,
            "Sync Status",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description  = "Background sync status"
            setSound(null, null)
            nm.createNotificationChannel(this)
        }

        // Daily Reminders — DEFAULT importance
        NotificationChannel(
            "widjett_reminders",
            "Daily Reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Daily reminders for tasks and calendar events"
            enableVibration(true)
            nm.createNotificationChannel(this)
        }
    }

    // ── Active Timer running ──────────────────────────────────────────────────

    fun buildTimerRunningNotification(
        ctx: Context,
        remainingSeconds: Int,
        targetEndTimeMs: Long,
        isRunning: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            ctx, 100,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("navigate", "timer")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseResumeIntent = PendingIntent.getBroadcast(
            ctx, 101,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = if (isRunning) AlarmReceiver.ACTION_PAUSE_TIMER else AlarmReceiver.ACTION_RESUME_TIMER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val resetIntent = PendingIntent.getBroadcast(
            ctx, 102,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_RESET_TIMER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hh = remainingSeconds / 3600
        val mm = (remainingSeconds % 3600) / 60
        val ss = remainingSeconds % 60
        val formattedTime = if (hh > 0) "%02d:%02d:%02d".format(hh, mm, ss) else "%02d:%02d".format(mm, ss)

        val builder = NotificationCompat.Builder(ctx, CHANNEL_TIMER_RUNNING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏱️ Timer")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (isRunning && targetEndTimeMs > System.currentTimeMillis()) {
            builder.setContentText("Counting down")
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(targetEndTimeMs)
                .setShowWhen(true)
        } else {
            builder.setContentText("Paused • $formattedTime")
                .setUsesChronometer(false)
                .setShowWhen(false)
        }

        if (isRunning) {
            builder.addAction(0, "Pause", pauseResumeIntent)
        } else {
            builder.addAction(0, "Resume", pauseResumeIntent)
        }
        builder.addAction(0, "Reset", resetIntent)

        return builder.build()
    }


    // ── Timer done ────────────────────────────────────────────────────────────

    fun showTimerDoneNotification(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("navigate", "timer")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = PendingIntent.getBroadcast(
            ctx, 99,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_DISMISS_TIMER
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(ctx, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏰ Timer finished!")
            .setContentText("Your timer has ended. Tap to stop alarm.")
            .setContentIntent(openIntent)
            .addAction(0, "Dismiss", dismissIntent)
            .setDeleteIntent(dismissIntent)
            .setAutoCancel(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        nm.notify(NOTIF_TIMER_DONE, notif)
    }

    // ── Alarm fired ───────────────────────────────────────────────────────────

    fun buildAlarmNotification(
        ctx: Context,
        label: String,
        alarmId: String,
        ringtoneUri: String? = null,
        snoozeMinutes: Int = 5
    ): Notification {
        // Full-screen intent shows takeover UI on lock screen
        val fullScreenIntent = PendingIntent.getActivity(
            ctx, alarmId.hashCode(),
            Intent(ctx, AlarmFullScreenActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION
                putExtra("alarm_label", label)
                putExtra("alarm_id", alarmId)
                putExtra("ringtone_uri", ringtoneUri)
                putExtra("snooze_minutes", snoozeMinutes)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = PendingIntent.getBroadcast(
            ctx, alarmId.hashCode() + 1,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_DISMISS_ALARM
                putExtra("alarm_id", alarmId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = PendingIntent.getBroadcast(
            ctx, alarmId.hashCode() + 2,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_SNOOZE_ALARM
                putExtra("alarm_id", alarmId)
                putExtra("alarm_label", label)
                putExtra("ringtone_uri", ringtoneUri)
                putExtra("snooze_minutes", snoozeMinutes)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(ctx, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("⏰ ${label.ifBlank { "Alarm" }}")
            .setContentText("Tap to dismiss or snooze")
            .setFullScreenIntent(fullScreenIntent, true)
            .addAction(0, "Snooze ($snoozeMinutes m)", snoozeIntent)
            .addAction(0, "Dismiss", dismissIntent)
            .setAutoCancel(false)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }
}
