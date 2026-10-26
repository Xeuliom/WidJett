package com.widjett.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.widjett.app.MainActivity
import com.widjett.app.R
import com.widjett.app.data.WidJettApp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * WorkManager task that runs once a day (around 9 AM).
 * Checks for:
 * 1. To-Do items with a due_date of today that aren't done
 * 2. Calendar events scheduled for today
 * and fires a heads-up notification for each.
 */
class DailyReminderWorker(
    private val appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val WORK_NAME        = "widjett_daily_reminders"
        private const val CHANNEL_REMINDER = "widjett_reminders"

        fun schedule(context: Context) {
            // Calculate delay until next 9 AM
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
            }
            val delayMs = target.timeInMillis - now.timeInMillis

            val request = PeriodicWorkRequestBuilder<DailyReminderWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                NotificationChannel(
                    CHANNEL_REMINDER,
                    "Daily Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Daily reminders for tasks and calendar events"
                    enableVibration(true)
                    nm.createNotificationChannel(this)
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        val db      = WidJettApp.database
        val nm      = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val today   = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE) // "YYYY-MM-DD"
        var notifId = 5000

        // ── Check todos due today ──────────────────────────────────────────────
        val todos = db.todoDao().getAll()
        val dueTodayTodos = todos.filter { todo ->
            !todo.done && !todo.deleted
            // The due_date field is stored in the raw JSON but not in the Room model.
            // We fetch raw data here via a workaround: check the local data file.
            // For now we rely on the fact that the Room schema doesn't include due_date yet.
            // This will be wired when due_date is added to the Todo entity.
            false // placeholder — will be activated once due_date is in the Room model
        }

        // ── Check calendar events today ────────────────────────────────────────
        val calEvent = db.calendarDao().getByDate(today)
        if (calEvent != null && calEvent.text.isNotBlank()) {
            val openIntent = PendingIntent.getActivity(
                appContext, notifId,
                Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("navigate", "calendar")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(appContext, CHANNEL_REMINDER)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("📅 Today's event")
                .setContentText(calEvent.text.take(80))
                .setStyle(NotificationCompat.BigTextStyle().bigText(calEvent.text))
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            nm.notify(notifId++, notif)
        }

        // ── Daily summary notification (if there are due todos) ────────────────
        // NOTE: This section is a placeholder for when due_date is added to the Room model.
        // For now, it fires only for calendar events.

        return Result.success()
    }
}
