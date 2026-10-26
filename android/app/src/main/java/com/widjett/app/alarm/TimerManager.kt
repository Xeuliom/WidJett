package com.widjett.app.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.widjett.app.notifications.NotificationHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    EXPIRED
}

object TimerManager {

    private const val PREFS_NAME = "widjett_timer_manager_prefs"
    private const val KEY_STATUS = "timer_status"
    private const val KEY_TOTAL_SECONDS = "timer_total_seconds"
    private const val KEY_REMAINING_SECONDS = "timer_remaining_seconds"
    private const val KEY_TARGET_END_TIME_MS = "timer_target_end_time_ms"
    private const val EXACT_ALARM_REQ_CODE = 8881

    private val _status = MutableStateFlow(TimerStatus.IDLE)
    val status: StateFlow<TimerStatus> = _status.asStateFlow()

    private val _remainingSeconds = MutableStateFlow(0)
    val remainingSeconds: StateFlow<Int> = _remainingSeconds.asStateFlow()

    private val _totalSeconds = MutableStateFlow(0)
    val totalSeconds: StateFlow<Int> = _totalSeconds.asStateFlow()

    @Volatile
    private var targetEndTimeMs: Long = 0L

    private var isInitialized = false
    private var tickerJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    fun getTargetEndTime(): Long = targetEndTimeMs

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (isInitialized) return
        isInitialized = true

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedStatusName = prefs.getString(KEY_STATUS, TimerStatus.IDLE.name) ?: TimerStatus.IDLE.name
        val savedTotal = prefs.getInt(KEY_TOTAL_SECONDS, 0)
        val savedRemaining = prefs.getInt(KEY_REMAINING_SECONDS, 0)
        val savedTarget = prefs.getLong(KEY_TARGET_END_TIME_MS, 0L)

        _totalSeconds.value = savedTotal
        targetEndTimeMs = savedTarget

        when (savedStatusName) {
            TimerStatus.RUNNING.name -> {
                val now = System.currentTimeMillis()
                if (savedTarget in 1..now) {
                    // Timer finished while app was backgrounded or terminated
                    onTimerExpired(context)
                } else if (savedTarget > now) {
                    val rem = max(0, ((savedTarget - now + 999) / 1000).toInt())
                    _remainingSeconds.value = rem
                    _status.value = TimerStatus.RUNNING
                    startTicker(context)
                } else {
                    _status.value = TimerStatus.IDLE
                    _remainingSeconds.value = 0
                    _totalSeconds.value = 0
                }
            }
            TimerStatus.PAUSED.name -> {
                _remainingSeconds.value = savedRemaining
                _status.value = TimerStatus.PAUSED
            }
            TimerStatus.EXPIRED.name -> {
                _remainingSeconds.value = 0
                _status.value = TimerStatus.EXPIRED
            }
            else -> {
                _status.value = TimerStatus.IDLE
                _remainingSeconds.value = 0
                _totalSeconds.value = 0
            }
        }
    }

    fun start(context: Context, totalSecs: Int) {
        if (totalSecs <= 0) return
        ensureInitialized(context)

        context.stopTimerSound()
        cancelDoneNotification(context)

        _totalSeconds.value = totalSecs
        _remainingSeconds.value = totalSecs
        _status.value = TimerStatus.RUNNING
        targetEndTimeMs = System.currentTimeMillis() + (totalSecs * 1000L)

        savePrefs(context)
        scheduleExactAlarm(context, targetEndTimeMs)
        startService(context)
        startTicker(context)
    }

    fun pause(context: Context) {
        ensureInitialized(context)
        if (_status.value != TimerStatus.RUNNING) return

        tickerJob?.cancel()
        tickerJob = null

        val now = System.currentTimeMillis()
        val rem = max(0, ((targetEndTimeMs - now + 999) / 1000).toInt())
        _remainingSeconds.value = rem
        _status.value = TimerStatus.PAUSED

        cancelExactAlarm(context)
        savePrefs(context)
        updateService(context)
    }

    fun resume(context: Context) {
        ensureInitialized(context)
        if (_status.value != TimerStatus.PAUSED) return

        val rem = _remainingSeconds.value
        if (rem <= 0) {
            reset(context)
            return
        }

        _status.value = TimerStatus.RUNNING
        targetEndTimeMs = System.currentTimeMillis() + (rem * 1000L)

        savePrefs(context)
        scheduleExactAlarm(context, targetEndTimeMs)
        updateService(context)
        startTicker(context)
    }

    fun reset(context: Context) {
        ensureInitialized(context)

        tickerJob?.cancel()
        tickerJob = null

        _status.value = TimerStatus.IDLE
        _remainingSeconds.value = 0
        _totalSeconds.value = 0
        targetEndTimeMs = 0L

        cancelExactAlarm(context)
        stopService(context)
        context.stopTimerSound()
        cancelDoneNotification(context)
        savePrefs(context)
    }

    fun dismiss(context: Context) {
        reset(context)
    }

    fun onTimerExpired(context: Context) {
        ensureInitialized(context)

        tickerJob?.cancel()
        tickerJob = null

        _status.value = TimerStatus.EXPIRED
        _remainingSeconds.value = 0
        targetEndTimeMs = 0L

        cancelExactAlarm(context)
        stopService(context)
        savePrefs(context)

        // Ring alarm sound and vibration
        context.playTimerSound()
        // Show completion notification
        NotificationHelper.showTimerDoneNotification(context)
    }

    private fun startTicker(context: Context) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (_status.value == TimerStatus.RUNNING) {
                val now = System.currentTimeMillis()
                val rem = max(0, ((targetEndTimeMs - now + 999) / 1000).toInt())
                _remainingSeconds.value = rem
                if (rem <= 0) {
                    onTimerExpired(context)
                    break
                }
                delay(250)
            }
        }
    }

    private fun startService(context: Context) {
        val intent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_START
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun updateService(context: Context) {
        val intent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_UPDATE
        }
        try {
            context.startService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopService(context: Context) {
        val intent = Intent(context, TimerService::class.java).apply {
            action = TimerService.ACTION_STOP
        }
        try {
            context.startService(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun scheduleExactAlarm(context: Context, triggerAtMillis: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TIMER_DONE
        }
        val pi = PendingIntent.getBroadcast(
            context,
            EXACT_ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (e: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cancelExactAlarm(context: Context) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_TIMER_DONE
            }
            val pi = PendingIntent.getBroadcast(
                context,
                EXACT_ALARM_REQ_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun cancelDoneNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NotificationHelper.NOTIF_TIMER_DONE)
    }

    private fun savePrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_STATUS, _status.value.name)
            .putInt(KEY_TOTAL_SECONDS, _totalSeconds.value)
            .putInt(KEY_REMAINING_SECONDS, _remainingSeconds.value)
            .putLong(KEY_TARGET_END_TIME_MS, targetEndTimeMs)
            .apply()
    }
}
