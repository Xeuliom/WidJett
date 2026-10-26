package com.widjett.app.ui.screens

// Auto-deploy trigger

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import com.widjett.app.alarm.TimerManager
import com.widjett.app.alarm.TimerStatus
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.widjett.app.alarm.playTimerSound
import com.widjett.app.alarm.stopTimerSound
import com.widjett.app.data.models.AlarmItem
import com.widjett.app.notifications.NotificationHelper
import com.widjett.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

// Colors matching the modern dark clock screenshots
private val GreenAccent     = Color(0xFF22C55E)
private val DarkCardBg      = Color(0xFF242426)
private val ChipDarkBg      = Color(0xFF2C2C2E)
private val ModalBg         = Color(0xFF141416)
private val TextMuted       = Color(0xFF8E8E93)
private val WheelLineColor  = Color.White.copy(alpha = 0.12f)

// ─── Tab host ─────────────────────────────────────────────────────────────────

@Composable
fun TimerScreen(
    alarms:      List<AlarmItem>,
    onAddAlarm:  (label: String, hour: Int, minute: Int, days: Int, ringtoneUri: String, ringtoneTitle: String, snoozeMinutes: Int, snoozeCount: Int) -> Unit,
    onToggle:    (AlarmItem) -> Unit,
    onUpdate:    (AlarmItem) -> Unit,
    onDelete:    (AlarmItem) -> Unit,
    onBack:      () -> Unit,
    syncStatus:  String = "offline"
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("⏱  Timer", "⏰  Alarms")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back", tint = TextMuted)
            }
            Spacer(Modifier.weight(1f))
            Text(
                tabs[selectedTab].uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.weight(1f))
            SyncStatusChip(syncStatus = syncStatus, modifier = Modifier.padding(end = 4.dp))
        }

        // Tab switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = idx == selectedTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) GreenAccent.copy(alpha = 0.18f) else DarkCardBg
                        )
                        .border(
                            1.dp,
                            if (active) GreenAccent.copy(alpha = 0.6f) else Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { selectedTab = idx }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize   = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color      = if (active) GreenAccent else TextMuted
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Content
        when (selectedTab) {
            0 -> TimerContent()
            1 -> AlarmContent(
                alarms     = alarms,
                onAddAlarm = onAddAlarm,
                onToggle   = onToggle,
                onUpdate   = onUpdate,
                onDelete   = onDelete
            )
        }
    }
}

// ─── Timer Preset Model & Persistent Storage ──────────────────────────────────

private data class TimerPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val hours: Int,
    val minutes: Int,
    val seconds: Int,
    val isCustom: Boolean = false
) {
    fun formatDuration(): String = "%02d:%02d:%02d".format(hours, minutes, seconds)
}

private object TimerPresetStore {
    private const val PREFS_NAME = "widjett_timer_presets"
    private const val KEY_PRESETS = "presets_json"
    private val gson = Gson()

    val defaultPresets = listOf(
        TimerPreset(name = "Brush teeth", hours = 0, minutes = 2, seconds = 0, isCustom = false),
        TimerPreset(name = "Boil eggs",   hours = 0, minutes = 10, seconds = 0, isCustom = false),
        TimerPreset(name = "Facial mask", hours = 0, minutes = 15, seconds = 0, isCustom = false),
        TimerPreset(name = "Nap",         hours = 0, minutes = 30, seconds = 0, isCustom = false)
    )

    fun load(context: Context): List<TimerPreset> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_PRESETS, null) ?: return defaultPresets
        return try {
            val type = object : TypeToken<List<TimerPreset>>() {}.type
            val list = gson.fromJson<List<TimerPreset>>(json, type)
            if (list.isNullOrEmpty()) defaultPresets else list
        } catch (e: Exception) {
            defaultPresets
        }
    }

    fun save(context: Context, presets: List<TimerPreset>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PRESETS, gson.toJson(presets)).apply()
    }
}

// ─── Timer tab ────────────────────────────────────────────────────────────────

@Composable
private fun TimerContent() {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        TimerManager.ensureInitialized(context)
    }

    val timerStatus by TimerManager.status.collectAsState()
    val remaining by TimerManager.remainingSeconds.collectAsState()
    val totalSeconds by TimerManager.totalSeconds.collectAsState()

    val running = timerStatus == TimerStatus.RUNNING
    val finished = timerStatus == TimerStatus.EXPIRED

    // Swipe wheel values
    var selectedHours   by remember { mutableIntStateOf(0) }
    var selectedMinutes by remember { mutableIntStateOf(15) }
    var selectedSeconds by remember { mutableIntStateOf(0) }

    var showAddPresetDialog by remember { mutableStateOf(false) }
    var newlyAddedId        by remember { mutableStateOf<String?>(null) }
    var bannerMessage       by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val presetListState = rememberLazyListState()

    var presets by remember {
        mutableStateOf(TimerPresetStore.load(context))
    }

    val progress = if (totalSeconds > 0) remaining.toFloat() / totalSeconds else 0f

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.35f,
        targetValue   = 1f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "pa"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (timerStatus == TimerStatus.IDLE) {
            // ── Wheel Selector (Screenshot 2) ──────────────────────────────────
            Spacer(Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center
            ) {
                // Subtle divider lines above and below center row
                HorizontalDivider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .offset(y = (-33).dp),
                    thickness = 1.dp,
                    color = Color.White.copy(alpha = 0.08f)
                )
                HorizontalDivider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .offset(y = 33.dp),
                    thickness = 1.dp,
                    color = Color.White.copy(alpha = 0.08f)
                )

                // 3 Swipeable Wheel Pickers: HH : MM : SS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    WheelPicker(
                        value         = selectedHours,
                        range         = 0..23,
                        onValueChange = { selectedHours = it },
                        itemHeight    = 66.dp,
                        fontSize      = 46.sp,
                        modifier      = Modifier.weight(1f)
                    )

                    Text(
                        ":",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    WheelPicker(
                        value         = selectedMinutes,
                        range         = 0..59,
                        onValueChange = { selectedMinutes = it },
                        itemHeight    = 66.dp,
                        fontSize      = 46.sp,
                        modifier      = Modifier.weight(1f)
                    )

                    Text(
                        ":",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    WheelPicker(
                        value         = selectedSeconds,
                        range         = 0..59,
                        onValueChange = { selectedSeconds = it },
                        itemHeight    = 66.dp,
                        fontSize      = 46.sp,
                        modifier      = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ── Frequently Used Timers Header ──────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Frequently used timers",
                    color = TextMuted,
                    fontSize = 14.sp
                )
                if (presets.size > 4) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "(${presets.size})",
                        color = GreenAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { showAddPresetDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Add", color = GreenAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Quick Confirmation Banner when preset is added
            AnimatedVisibility(
                visible = bannerMessage != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                bannerMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(GreenAccent.copy(alpha = 0.18f))
                            .border(1.dp, GreenAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✓ $msg",
                            color = GreenAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            // Preset List
            LazyColumn(
                state = presetListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)
            ) {
                items(presets, key = { it.id }) { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(DarkCardBg)
                            .border(
                                1.dp,
                                if (preset.id == newlyAddedId) GreenAccent else Color.Transparent,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                selectedHours   = preset.hours
                                selectedMinutes = preset.minutes
                                selectedSeconds = preset.seconds
                            }
                            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                preset.name,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal
                            )
                            if (preset.isCustom) {
                                Text("Custom timer", color = TextMuted, fontSize = 11.sp)
                            }
                        }
                        Text(
                            preset.formatDuration(),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (preset.isCustom) {
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    val updated = presets.filterNot { it.id == preset.id }
                                    presets = updated
                                    TimerPresetStore.save(context, updated)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Delete preset",
                                    tint = TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── Big Green Circular Start Button (Screenshot 2) ─────────────────
            Box(
                modifier = Modifier
                    .padding(bottom = 28.dp, top = 8.dp)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(GreenAccent)
                    .clickable {
                        val total = selectedHours * 3600 + selectedMinutes * 60 + selectedSeconds
                        if (total > 0) {
                            TimerManager.start(context, total)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Start Timer",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

        } else {
            // ── Active Countdown / Ringing Alarm View ──────────────────────────
            Spacer(Modifier.weight(1f))

            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
                val ringColor = when {
                    finished        -> DangerRed.copy(alpha = pulseAlpha)
                    progress > 0.5f -> GreenAccent
                    progress > 0.2f -> Color(0xFFFFAA44)
                    else            -> DangerRed
                }

                CircularProgressIndicator(
                    progress    = { if (finished) 1f else progress },
                    modifier    = Modifier.size(260.dp),
                    strokeWidth = 10.dp,
                    color       = ringColor,
                    trackColor  = DarkCardBg,
                    strokeCap   = StrokeCap.Round
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val hh = remaining / 3600
                    val mm = (remaining % 3600) / 60
                    val ss = remaining % 60
                    val timeString = if (hh > 0) "%02d:%02d:%02d".format(hh, mm, ss) else "%02d:%02d".format(mm, ss)

                    Text(
                        timeString,
                        fontSize      = 50.sp,
                        fontWeight    = FontWeight.Bold,
                        color         = if (finished) DangerRed.copy(alpha = pulseAlpha) else Color.White,
                        letterSpacing = (-1).sp
                    )

                    Spacer(Modifier.height(6.dp))

                    if (finished) {
                        Text("⏰ Time's up!", color = DangerRed, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    } else if (running) {
                        Text("Timer running", color = TextMuted, fontSize = 13.sp)
                    } else {
                        Text("Paused", color = TextMuted, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(36.dp))

            // Bottom action buttons for active/finished timer
            if (finished) {
                // Prominent Stop Alarm Button
                Button(
                    onClick = {
                        TimerManager.dismiss(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    shape  = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(54.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Stop Alarm", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (running) {
                        OutlinedButton(
                            onClick = { TimerManager.pause(context) },
                            border  = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                            shape   = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Pause", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = { TimerManager.resume(context) },
                            colors  = ButtonDefaults.buttonColors(containerColor = GreenAccent),
                            shape   = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text("Resume", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            TimerManager.reset(context)
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        shape  = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = TextMuted)
                        Spacer(Modifier.width(6.dp))
                        Text("Reset", color = TextMuted)
                    }
                }
            }

            Spacer(Modifier.weight(1f))
        }
    }

    // Add preset dialog
    if (showAddPresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPresetDialog = false },
            containerColor   = DarkCardBg,
            title = { Text("Save Preset", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add %02d:%02d:%02d to frequently used timers".format(selectedHours, selectedMinutes, selectedSeconds),
                        color = TextMuted, fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        placeholder = { Text("Preset name (e.g. Tea, Rest)", color = TextMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = GreenAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = presetName.trim().ifBlank { "Custom" }
                        val newPreset = TimerPreset(
                            name = name,
                            hours = selectedHours,
                            minutes = selectedMinutes,
                            seconds = selectedSeconds,
                            isCustom = true
                        )
                        val updated = presets + newPreset
                        presets = updated
                        TimerPresetStore.save(context, updated)
                        newlyAddedId = newPreset.id
                        bannerMessage = "Added \"$name\" (${newPreset.formatDuration()})"
                        showAddPresetDialog = false

                        coroutineScope.launch {
                            delay(100)
                            presetListState.animateScrollToItem(updated.size - 1)
                            delay(3500)
                            newlyAddedId = null
                            bannerMessage = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GreenAccent)
                ) { Text("Save", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddPresetDialog = false }) {
                    Text("Cancel", color = TextMuted)
                }
            }
        )
    }
}

// ─── Alarm tab ────────────────────────────────────────────────────────────────

@Composable
private fun AlarmContent(
    alarms:     List<AlarmItem>,
    onAddAlarm: (label: String, hour: Int, minute: Int, days: Int, ringtoneUri: String, ringtoneTitle: String, snoozeMinutes: Int, snoozeCount: Int) -> Unit,
    onToggle:   (AlarmItem) -> Unit,
    onUpdate:   (AlarmItem) -> Unit,
    onDelete:   (AlarmItem) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingAlarm  by remember { mutableStateOf<AlarmItem?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (alarms.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("⏰", fontSize = 48.sp)
                Spacer(Modifier.height(16.dp))
                Text("No alarms set", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Tap + to create an alarm.\nAlarms also sync with your desktop.",
                    color     = TextMuted,
                    fontSize  = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 88.dp)
            ) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmRow(
                        alarm    = alarm,
                        onToggle = { onToggle(alarm) },
                        onEdit   = { editingAlarm = alarm },
                        onDelete = { onDelete(alarm) }
                    )
                }
            }
        }

        // FAB (+)
        FloatingActionButton(
            onClick        = { showAddDialog = true },
            modifier       = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp),
            containerColor = GreenAccent,
            contentColor   = Color.White,
            shape          = CircleShape
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Alarm", modifier = Modifier.size(28.dp))
        }
    }

    // Add dialog
    if (showAddDialog) {
        AlarmDialog(
            existing  = null,
            onSave    = { label, hour, minute, days, ringUri, ringTitle, sMins, sCount ->
                onAddAlarm(label, hour, minute, days, ringUri, ringTitle, sMins, sCount)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }

    // Edit dialog
    editingAlarm?.let { alarm ->
        AlarmDialog(
            existing  = alarm,
            onSave    = { label, hour, minute, days, ringUri, ringTitle, sMins, sCount ->
                onUpdate(alarm.copy(
                    label         = label,
                    hour          = hour,
                    minute        = minute,
                    days          = days,
                    ringtoneUri   = ringUri,
                    ringtoneTitle = ringTitle,
                    snoozeMinutes = sMins,
                    snoozeCount   = sCount
                ))
                editingAlarm = null
            },
            onDismiss = { editingAlarm = null }
        )
    }
}

// ─── Alarm Row ────────────────────────────────────────────────────────────────

@Composable
private fun AlarmRow(
    alarm:    AlarmItem,
    onToggle: () -> Unit,
    onEdit:   () -> Unit,
    onDelete: () -> Unit
) {
    val h12       = if (alarm.hour % 12 == 0) 12 else alarm.hour % 12
    val period    = if (alarm.hour < 12) "AM" else "PM"
    val display   = "%d:%02d %s".format(h12, alarm.minute, period)
    val dayNames  = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    val activeDays = (0..6).filter { alarm.days and (1 shl it) != 0 }
    val repeatLabel = when {
        alarm.days == 0                  -> "Once"
        activeDays.size == 7             -> "Every day"
        activeDays == listOf(0,1,2,3,4)  -> "Weekdays"
        activeDays == listOf(5,6)        -> "Weekends"
        else -> activeDays.joinToString(" ") { dayNames[it] }
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkCardBg)
            .border(
                1.dp,
                if (alarm.enabled) GreenAccent.copy(alpha = 0.35f) else Color.Transparent,
                RoundedCornerShape(16.dp)
            )
            .clickable { onEdit() }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                display,
                fontSize      = 28.sp,
                fontWeight    = FontWeight.Bold,
                color         = if (alarm.enabled) Color.White else TextMuted,
                letterSpacing = (-0.5).sp
            )
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (alarm.label.isNotBlank()) {
                    Text(alarm.label, color = TextMuted, fontSize = 12.sp)
                    Text("·", color = TextMuted, fontSize = 12.sp)
                }
                Text(repeatLabel, color = TextMuted, fontSize = 12.sp)
            }
        }

        // Green switch
        Switch(
            checked  = alarm.enabled,
            onCheckedChange = { onToggle() },
            colors   = SwitchDefaults.colors(
                checkedThumbColor   = Color.White,
                checkedTrackColor   = GreenAccent,
                uncheckedThumbColor = TextMuted,
                uncheckedTrackColor = ChipDarkBg
            )
        )

        Spacer(Modifier.width(8.dp))

        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DangerRed.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title  = { Text("Delete alarm?", color = Color.White) },
            text   = { Text("This alarm will be removed.", color = TextMuted) },
            confirmButton = {
                TextButton(onClick = { onDelete(); showDeleteConfirm = false }) {
                    Text("Delete", color = DangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = TextMuted)
                }
            },
            containerColor = DarkCardBg
        )
    }
}

// ─── Add / Edit Alarm Dialog (Screenshot 1) ───────────────────────────────────

@Composable
private fun AlarmDialog(
    existing:  AlarmItem?,
    onSave:    (label: String, hour: Int, minute: Int, days: Int, ringtoneUri: String, ringtoneTitle: String, snoozeMinutes: Int, snoozeCount: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context        = LocalContext.current
    var label          by remember { mutableStateOf(existing?.label ?: "") }
    var hour           by remember { mutableIntStateOf(existing?.hour ?: 7) }
    var minute         by remember { mutableIntStateOf(existing?.minute ?: 0) }
    var dayMask        by remember { mutableIntStateOf(existing?.days ?: 0) }
    var vibrateEnabled by remember { mutableStateOf(true) }
    var ringtoneUri    by remember { mutableStateOf(existing?.ringtoneUri ?: "") }
    var ringtoneTitle  by remember { mutableStateOf(existing?.ringtoneTitle ?: "Default alarm sound") }
    var snoozeMinutes  by remember { mutableIntStateOf(existing?.snoozeMinutes ?: 5) }
    var snoozeCount    by remember { mutableIntStateOf(existing?.snoozeCount ?: 3) }
    var showSnoozeModal by remember { mutableStateOf(false) }
    var isCustomMode   by remember {
        mutableStateOf(existing != null && existing.days != 0 && existing.days != 31 && existing.days != 127)
    }

    val isEdit = existing != null
    val dayLabels = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                ringtoneUri = uri.toString()
                val r = RingtoneManager.getRingtone(context, uri)
                ringtoneTitle = r?.getTitle(context) ?: "Custom ringtone"
            } else {
                ringtoneUri = "silent"
                ringtoneTitle = "Silent"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ModalBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // ── Top Header: Cancel | New alarm | Done ──────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = GreenAccent, fontSize = 16.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (isEdit) "Edit alarm" else "New alarm",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        onSave(label.trim(), hour, minute, dayMask, ringtoneUri, ringtoneTitle, snoozeMinutes, snoozeCount)
                    }) {
                        Text("Done", color = GreenAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Subtitle: "Next alarm in X"
                Text(
                    text = calculateNextAlarmText(hour, minute, dayMask),
                    color = TextMuted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 16.dp)
                )

                // ── Wheel Card (Screenshot 1) ──────────────────────────────────
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(DarkCardBg)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Divider lines above and below center row
                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .offset(y = (-28).dp),
                        thickness = 1.dp,
                        color = WheelLineColor
                    )
                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .offset(y = 28.dp),
                        thickness = 1.dp,
                        color = WheelLineColor
                    )

                    // 2-column Swipeable Wheel: Hour and Minute
                    Row(
                        modifier = Modifier.fillMaxWidth(0.85f),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WheelPicker(
                            value         = hour,
                            range         = 0..23,
                            onValueChange = { hour = it },
                            itemHeight    = 56.dp,
                            fontSize      = 38.sp,
                            modifier      = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(24.dp))
                        WheelPicker(
                            value         = minute,
                            range         = 0..59,
                            onValueChange = { minute = it },
                            itemHeight    = 56.dp,
                            fontSize      = 38.sp,
                            modifier      = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ── Quick Chips Row (Screenshot 1) ─────────────────────────────
                // Horizontally scrollable so chips never get squished or wrap awkwardly
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isRingOnce = !isCustomMode && dayMask == 0
                    val isWeekdays = !isCustomMode && dayMask == 31 // Mo..Fr
                    val isEveryDay = !isCustomMode && dayMask == 127 // Mo..Su
                    val isCustom   = isCustomMode

                    QuickChip(
                        label    = "Ring once",
                        selected = isRingOnce,
                        onClick  = {
                            isCustomMode = false
                            dayMask = 0
                        }
                    )
                    QuickChip(
                        label    = "Weekdays",
                        selected = isWeekdays,
                        onClick  = {
                            isCustomMode = false
                            dayMask = 31
                        }
                    )
                    QuickChip(
                        label    = "Every day",
                        selected = isEveryDay,
                        onClick  = {
                            isCustomMode = false
                            dayMask = 127
                        }
                    )
                    QuickChip(
                        label    = "Custom",
                        selected = isCustom,
                        onClick  = {
                            isCustomMode = true
                            if (dayMask == 0) {
                                val todayCal = Calendar.getInstance()
                                val todayIndex = when (todayCal.get(Calendar.DAY_OF_WEEK)) {
                                    Calendar.MONDAY    -> 0
                                    Calendar.TUESDAY   -> 1
                                    Calendar.WEDNESDAY -> 2
                                    Calendar.THURSDAY  -> 3
                                    Calendar.FRIDAY    -> 4
                                    Calendar.SATURDAY  -> 5
                                    Calendar.SUNDAY    -> 6
                                    else               -> 0
                                }
                                dayMask = (1 shl todayIndex)
                            }
                        }
                    )
                }

                // Custom days selector (if custom mode is active)
                AnimatedVisibility(
                    visible = isCustomMode,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(DarkCardBg)
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            dayLabels.forEachIndexed { idx, day ->
                                val active = (dayMask and (1 shl idx)) != 0
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (active) GreenAccent else ChipDarkBg)
                                        .border(
                                            1.dp,
                                            if (active) GreenAccent else Color.White.copy(alpha = 0.08f),
                                            CircleShape
                                        )
                                        .clickable {
                                            dayMask = if (active) dayMask and (1 shl idx).inv()
                                                      else dayMask or (1 shl idx)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        day,
                                        fontSize   = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color      = if (active) Color.White else TextMuted
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        val activeDays = (0..6).filter { dayMask and (1 shl it) != 0 }
                        val repeatSummary = when {
                            activeDays.isEmpty() -> "Will ring once"
                            activeDays.size == 7 -> "Repeats every day"
                            activeDays == listOf(0, 1, 2, 3, 4) -> "Repeats on weekdays"
                            activeDays == listOf(5, 6) -> "Repeats on weekends"
                            else -> "Repeats on " + activeDays.joinToString(", ") { dayLabels[it] }
                        }

                        Text(
                            text = repeatSummary,
                            color = if (activeDays.isNotEmpty()) GreenAccent else TextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // ── Settings Card (Screenshot 1) ───────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(DarkCardBg)
                ) {
                    // Item 1: Alarm name
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                    ) {
                        BasicTextField(
                            value = label,
                            onValueChange = { label = it },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 16.sp
                            ),
                            cursorBrush = SolidColor(GreenAccent),
                            singleLine = true,
                            decorationBox = { innerTextField ->
                                if (label.isEmpty()) {
                                    Text("Alarm name", color = TextMuted, fontSize = 16.sp)
                                }
                                innerTextField()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp)

                    // Item 2: Ringtone
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select alarm sound")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                    if (ringtoneUri.isNotBlank() && ringtoneUri != "silent") {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(ringtoneUri))
                                    } else {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                                    }
                                }
                                ringtonePickerLauncher.launch(intent)
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Ringtone", color = Color.White, fontSize = 16.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                ringtoneTitle.ifBlank { "Default alarm sound" },
                                color = TextMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp)

                    // Item 3: Vibrate
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Vibrate", color = Color.White, fontSize = 16.sp)
                        Spacer(Modifier.weight(1f))
                        Switch(
                            checked = vibrateEnabled,
                            onCheckedChange = { vibrateEnabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor   = Color.White,
                                checkedTrackColor   = GreenAccent,
                                uncheckedThumbColor = TextMuted,
                                uncheckedTrackColor = ChipDarkBg
                            )
                        )
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp)

                    // Item 4: Snooze
                    val snoozeSummary = when {
                        snoozeCount == 0  -> "Off"
                        snoozeCount >= 99 -> "$snoozeMinutes minutes, Continuous"
                        snoozeCount == 1  -> "$snoozeMinutes minutes, 1 time"
                        else              -> "$snoozeMinutes minutes, $snoozeCount times"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSnoozeModal = true }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Snooze", color = Color.White, fontSize = 16.sp)
                            Spacer(Modifier.height(2.dp))
                            Text(snoozeSummary, color = TextMuted, fontSize = 13.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showSnoozeModal) {
        SnoozeOptionsDialog(
            initialMinutes = snoozeMinutes,
            initialCount   = snoozeCount,
            onConfirm      = { minutes, count ->
                snoozeMinutes = minutes
                snoozeCount   = count
                showSnoozeModal = false
            },
            onDismiss      = { showSnoozeModal = false }
        )
    }
}

// ─── Snooze Options Modal ─────────────────────────────────────────────────────

@Composable
private fun SnoozeOptionsDialog(
    initialMinutes: Int,
    initialCount:   Int,
    onConfirm:      (minutes: Int, count: Int) -> Unit,
    onDismiss:      () -> Unit
) {
    var selectedMinutes by remember { mutableIntStateOf(initialMinutes) }
    var selectedCount   by remember { mutableIntStateOf(initialCount) }

    val minuteOptions = listOf(5, 10, 15, 30)
    val countOptions  = listOf(
        1 to "1 time",
        2 to "2 times",
        3 to "3 times",
        99 to "Continuous"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor   = DarkCardBg,
        title = {
            Text("Snooze settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Interval Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("INTERVAL", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        minuteOptions.forEach { mins ->
                            val isSelected = selectedMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) GreenAccent else ChipDarkBg)
                                    .clickable { selectedMinutes = mins }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${mins}m",
                                    color = if (isSelected) Color.White else TextMuted,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }

                // Repeat Section
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("REPEAT", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    countOptions.forEach { (count, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedCount = count }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedCount == count,
                                onClick = { selectedCount = count },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = GreenAccent,
                                    unselectedColor = TextMuted
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedMinutes, selectedCount) }) {
                Text("OK", color = GreenAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted, fontSize = 15.sp)
            }
        }
    )
}

// ─── Quick Chip Component ─────────────────────────────────────────────────────

@Composable
private fun QuickChip(
    label:    String,
    selected: Boolean,
    onClick:  () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) GreenAccent else ChipDarkBg)
            .border(
                1.dp,
                if (selected) GreenAccent else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(50)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text       = label,
            fontSize   = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color      = if (selected) Color.White else Color(0xFFD1D1D6),
            maxLines   = 1,
            softWrap   = false
        )
    }
}

// ─── Dynamic Next Alarm Calculator ────────────────────────────────────────────

private fun calculateNextAlarmText(targetHour: Int, targetMinute: Int, days: Int = 0): String {
    val now = Calendar.getInstance()
    var target = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, targetHour)
        set(Calendar.MINUTE, targetMinute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    if (days == 0) {
        if (!target.after(now)) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
    } else {
        var found = false
        for (i in 0..7) {
            val checkCal = target.clone() as Calendar
            checkCal.add(Calendar.DAY_OF_YEAR, i)
            val dayBit = when (checkCal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY    -> 0
                Calendar.TUESDAY   -> 1
                Calendar.WEDNESDAY -> 2
                Calendar.THURSDAY  -> 3
                Calendar.FRIDAY    -> 4
                Calendar.SATURDAY  -> 5
                Calendar.SUNDAY    -> 6
                else               -> 0
            }
            if ((days and (1 shl dayBit)) != 0 && checkCal.after(now)) {
                target = checkCal
                found = true
                break
            }
        }
        if (!found) {
            if (!target.after(now)) {
                target.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
    }

    val diffMs = target.timeInMillis - now.timeInMillis
    val diffMins = (diffMs / (60 * 1000)).toInt()
    val hours = diffMins / 60
    val mins = diffMins % 60
    val daysDiff = hours / 24
    val remHours = hours % 24

    return when {
        daysDiff > 1 && remHours == 0 -> "Next alarm in $daysDiff days"
        daysDiff > 1                  -> "Next alarm in $daysDiff days, $remHours h"
        daysDiff == 1 && remHours == 0 && mins == 0 -> "Next alarm in 1 day"
        daysDiff == 1                 -> "Next alarm in 1 day, $remHours h ${mins} min"
        hours == 0 && mins <= 1       -> "Next alarm in less than a minute"
        hours == 0                    -> "Next alarm in $mins minutes"
        mins == 0                     -> if (hours == 1) "Next alarm in 1 hour" else "Next alarm in $hours hours"
        else                          -> "Next alarm in $hours h ${mins} min"
    }
}

// ─── Swipe Wheel Picker (Snap fling drum-roll) ────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    value:          Int,
    range:          IntRange,
    onValueChange:  (Int) -> Unit,
    modifier:       Modifier = Modifier,
    format:         (Int) -> String = { "%02d".format(it) },
    itemHeight:     Dp = 56.dp,
    fontSize:       TextUnit = 42.sp,
    selectedColor:  Color = Color.White,
    unselectedColor: Color = Color(0xFF6E6E73)
) {
    val count = range.last - range.first + 1
    val repeatFactor = 100
    val totalItems = count * repeatFactor
    val centerBase = (totalItems / 2) - ((totalItems / 2) % count)
    val clampedValue = value.coerceIn(range)
    val initialTargetCenter = centerBase + (clampedValue - range.first)
    val initialFirstIndex = initialTargetCenter - 1

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialFirstIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeight.toPx() }
    val haptic = LocalHapticFeedback.current

    var isProgrammaticScroll by remember { mutableStateOf(false) }

    // Calculate currently centered item index in LazyColumn
    val centerItemIndex by remember {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            val offset = listState.firstVisibleItemScrollOffset
            val extra = if (offset > itemHeightPx / 2f) 1 else 0
            first + 1 + extra
        }
    }

    // Convert centered item index to value in range
    val currentSelectedValue by remember {
        derivedStateOf {
            val raw = (centerItemIndex - centerBase) % count
            val normalized = (raw % count + count) % count
            range.first + normalized
        }
    }

    // Programmatic animation when external 'value' changes (e.g. FUR preset clicked)
    LaunchedEffect(value) {
        val targetVal = value.coerceIn(range)
        if (targetVal != currentSelectedValue && !listState.isScrollInProgress) {
            isProgrammaticScroll = true
            try {
                // Find shortest distance in circular loop
                val diff = (targetVal - currentSelectedValue) % count
                val shortest = when {
                    diff > count / 2  -> diff - count
                    diff < -count / 2 -> diff + count
                    else              -> diff
                }
                val targetCenter = centerItemIndex + shortest
                listState.animateScrollToItem(
                    index = targetCenter - 1,
                    scrollOffset = 0
                )
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    // Notify parent ONLY when user drags with finger, NOT during programmatic animation
    LaunchedEffect(currentSelectedValue) {
        if (!isProgrammaticScroll && currentSelectedValue != value) {
            onValueChange(currentSelectedValue)
            try {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } catch (e: Exception) {}
        }
    }

    Box(
        modifier = modifier.height(itemHeight * 3),
        contentAlignment = Alignment.Center
    ) {
        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(totalItems) { index ->
                val itemValue = range.first + ((index - centerBase) % count + count) % count
                val isSelected = (index == centerItemIndex)

                // High-performance static evaluation (NO animateFloatAsState allocations per item)
                val itemAlpha = if (isSelected) 1f else 0.35f
                val itemScale = if (isSelected) 1f else 0.82f

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!isSelected) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(index - 1)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text       = format(itemValue),
                        fontSize   = fontSize,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color      = (if (isSelected) selectedColor else unselectedColor).copy(alpha = itemAlpha),
                        textAlign  = TextAlign.Center,
                        modifier   = Modifier.graphicsLayer {
                            scaleX = itemScale
                            scaleY = itemScale
                        }
                    )
                }
            }
        }
    }
}
