package com.widjett.app.notifications

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.alarm.AlarmReceiver
import com.widjett.app.alarm.AlarmSoundPlayer
import com.widjett.app.ui.theme.*

/**
 * Full-screen activity shown on the lock screen when an alarm fires.
 * Shown over the keyguard so it appears even while the phone is locked.
 */
class AlarmFullScreenActivity : ComponentActivity() {

    private var alarmId: String = ""
    private var alarmLabel: String = ""
    private var ringtoneUri: String? = null
    private var snoozeMinutes: Int = 5

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        alarmId       = intent.getStringExtra("alarm_id")       ?: ""
        alarmLabel    = intent.getStringExtra("alarm_label")    ?: "Alarm"
        ringtoneUri   = intent.getStringExtra("ringtone_uri")
        snoozeMinutes = intent.getIntExtra("snooze_minutes", 5)

        // Show over lock screen
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        setContent {
            WidJettTheme {
                AlarmScreen(
                    label         = alarmLabel,
                    snoozeMinutes = snoozeMinutes,
                    onSnooze      = { snooze() },
                    onDismiss     = { dismiss() }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    private fun snooze() {
        sendBroadcast(
            android.content.Intent(this, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_SNOOZE_ALARM
                putExtra("alarm_id", alarmId)
                putExtra("alarm_label", alarmLabel)
                putExtra("ringtone_uri", ringtoneUri)
                putExtra("snooze_minutes", snoozeMinutes)
            }
        )
        finish()
    }

    private fun dismiss() {
        // Tell the receiver to cancel the notification and stop the service
        sendBroadcast(
            android.content.Intent(this, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_DISMISS_ALARM
                putExtra("alarm_id", alarmId)
            }
        )
        finish()
    }
}

// ─── Lock-screen UI ───────────────────────────────────────────────────────────

@Composable
private fun AlarmScreen(
    label: String,
    snoozeMinutes: Int,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue  = 1f,
        targetValue   = 1.12f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label         = "scale"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.25f,
        targetValue   = 0.55f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label         = "glow"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A0A18), Color(0xFF12082A), Color(0xFF0A0A18))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            // Pulsing bell
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(160.dp)
            ) {
                // Glow halo
                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(AccentViolet.copy(alpha = glowAlpha))
                )
                // Icon circle
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(AccentViolet.copy(0.9f), Color(0xFF4A35CC))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⏰", fontSize = 52.sp)
                }
            }

            // Label
            Text(
                text       = label.ifBlank { "Alarm" },
                fontSize   = 32.sp,
                fontWeight = FontWeight.Bold,
                color      = TextPrimary,
                textAlign  = TextAlign.Center
            )

            // Time
            val now = remember {
                val cal = java.util.Calendar.getInstance()
                "%02d:%02d".format(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
            }
            Text(now, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold,
                color = TextPrimary, letterSpacing = (-2).sp)

            Spacer(Modifier.height(8.dp))

            // Action Buttons: Snooze & Dismiss
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedButton(
                    onClick = onSnooze,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                ) {
                    Text(
                        "Snooze ($snoozeMinutes m)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White
                    )
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp),
                    shape  = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E))
                ) {
                    Text("Dismiss", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                }
            }
        }
    }
}

// Import needed for WidJettTheme reference from ui.theme
@Composable
private fun WidJettTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Color(0xFF0A0A18),
            surface    = Color(0xFF14141F)
        ),
        content = content
    )
}
