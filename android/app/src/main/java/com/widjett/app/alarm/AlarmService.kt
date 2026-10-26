package com.widjett.app.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.widjett.app.notifications.NotificationHelper

class AlarmService : Service() {

    companion object {
        const val ACTION_START = "START_ALARM"
        const val ACTION_STOP  = "STOP_ALARM"
    }

    private var soundPlayer: AlarmSoundPlayer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_START) {
            val alarmId     = intent.getStringExtra("alarm_id") ?: ""
            val label       = intent.getStringExtra("alarm_label") ?: ""
            val ringtoneUri = intent.getStringExtra("ringtone_uri")
            val snoozeMins  = intent.getIntExtra("snooze_minutes", 5)

            // Show notification and start foreground
            val notif = NotificationHelper.buildAlarmNotification(this, label, alarmId, ringtoneUri, snoozeMins)
            
            // For Android 14+ foreground service types are required, but ALARM is a special case.
            // Start foreground
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    alarmId.hashCode(), 
                    notif, 
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(alarmId.hashCode(), notif)
            }

            // Start ringing
            if (soundPlayer == null) {
                soundPlayer = AlarmSoundPlayer(this)
                soundPlayer?.play(ringtoneUri)
            }
        } else if (action == ACTION_STOP) {
            soundPlayer?.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        soundPlayer?.stop()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
