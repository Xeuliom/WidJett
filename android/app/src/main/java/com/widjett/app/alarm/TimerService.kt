package com.widjett.app.alarm

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.widjett.app.notifications.NotificationHelper

class TimerService : Service() {

    companion object {
        const val ACTION_START  = "com.widjett.app.TIMER_SERVICE_START"
        const val ACTION_UPDATE = "com.widjett.app.TIMER_SERVICE_UPDATE"
        const val ACTION_STOP   = "com.widjett.app.TIMER_SERVICE_STOP"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START

        when (action) {
            ACTION_STOP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START, ACTION_UPDATE -> {
                val status = TimerManager.status.value
                val isRunning = status == TimerStatus.RUNNING

                val notif = NotificationHelper.buildTimerRunningNotification(
                    ctx = this,
                    remainingSeconds = TimerManager.remainingSeconds.value,
                    targetEndTimeMs = TimerManager.getTargetEndTime(),
                    isRunning = isRunning
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NotificationHelper.NOTIF_TIMER_RUNNING,
                        notif,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NotificationHelper.NOTIF_TIMER_RUNNING, notif)
                }

                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NotificationHelper.NOTIF_TIMER_RUNNING, notif)
            }
        }

        return START_NOT_STICKY
    }
}
