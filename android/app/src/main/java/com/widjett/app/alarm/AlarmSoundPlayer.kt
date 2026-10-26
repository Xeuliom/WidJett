package com.widjett.app.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Handles playing the system alarm sound and vibrating.
 */
class AlarmSoundPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    fun play(customUriString: String? = null) {
        if (mediaPlayer != null) return

        try {
            val customUri = if (!customUriString.isNullOrBlank()) {
                android.net.Uri.parse(customUriString)
            } else null

            val alarmUri = customUri
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            mediaPlayer = MediaPlayer().apply {
                setDataSource(context, alarmUri)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        vibrate()
    }

    private fun vibrate() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        val pattern = longArrayOf(0, 500, 500) // wait, vibrate, sleep
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0)
        }
    }

    fun stop() {
        mediaPlayer?.let {
            if (it.isPlaying) it.stop()
            it.release()
        }
        mediaPlayer = null

        vibrator?.cancel()
        vibrator = null
    }
}

/**
 * Controller for timer completion alarm sound and vibration.
 * Plays a full looping alarm ringtone until explicitly stopped.
 */
object TimerAlarmController {
    private var soundPlayer: AlarmSoundPlayer? = null

    @Synchronized
    fun play(context: Context) {
        if (soundPlayer == null) {
            soundPlayer = AlarmSoundPlayer(context.applicationContext)
        }
        soundPlayer?.play()
    }

    @Synchronized
    fun stop() {
        soundPlayer?.stop()
        soundPlayer = null
    }

    @Synchronized
    fun isPlaying(): Boolean = soundPlayer != null
}

/** Extension to play full alarm sound and vibration when timer finishes */
fun Context.playTimerSound() {
    TimerAlarmController.play(this)
}

/** Extension to stop the timer alarm sound and vibration */
fun Context.stopTimerSound() {
    TimerAlarmController.stop()
}

