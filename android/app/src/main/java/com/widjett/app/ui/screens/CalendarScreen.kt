package com.widjett.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.data.models.CalendarEvent
import com.widjett.app.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JTStyle
import java.util.Locale

@Composable
fun CalendarScreen(
    events:    Map<String, CalendarEvent>,
    onSave:    (dateKey: String, text: String) -> Unit,
    onDelete:  (dateKey: String) -> Unit,
    onBack:    () -> Unit,
    syncStatus: String = "offline"
) {
    var displayMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var editingText  by remember { mutableStateOf("") }
    var showDialog   by remember { mutableStateOf(false) }

    val today = LocalDate.now()

    Column(modifier = Modifier.fillMaxSize().background(DeepBg)) {
        // ── Header ─────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF0E1A3A), DeepBg)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
            }
            Text("📅  CALENDAR", style = MaterialTheme.typography.labelSmall, color = TextDim,
                 modifier = Modifier.weight(1f))
            SyncStatusChip(syncStatus = syncStatus)
        }

        WidJettDivider()

        // ── Month navigation ──────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            IconButton(onClick = { displayMonth = displayMonth.minusMonths(1) }) {
                Icon(Icons.Default.ChevronLeft, "Prev", tint = TextPrimary)
            }
            Text(
                "${displayMonth.month.getDisplayName(JTStyle.FULL, Locale.getDefault())} ${displayMonth.year}",
                fontSize   = 18.sp,
                fontWeight = FontWeight.Bold,
                color      = TextPrimary
            )
            IconButton(onClick = { displayMonth = displayMonth.plusMonths(1) }) {
                Icon(Icons.Default.ChevronRight, "Next", tint = TextPrimary)
            }
        }

        // ── Day-of-week labels ────────────────────────────────────────────────
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            listOf("M","T","W","T","F","S","S").forEach { d ->
                Text(d, modifier = Modifier.weight(1f),
                     textAlign = TextAlign.Center,
                     style     = MaterialTheme.typography.labelSmall,
                     color     = TextDim)
            }
        }

        Spacer(Modifier.height(4.dp))

        // ── Grid ──────────────────────────────────────────────────────────────
        val firstDay  = displayMonth.atDay(1)
        val startDow  = firstDay.dayOfWeek.value  // 1=Mon … 7=Sun
        val daysInMonth = displayMonth.lengthOfMonth()

        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            var dayOfMonth = 1 - (startDow - 1)
            while (dayOfMonth <= daysInMonth) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (col in 1..7) {
                        if (dayOfMonth < 1 || dayOfMonth > daysInMonth) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val date     = displayMonth.atDay(dayOfMonth)
                            val dateKey  = date.toString()          // YYYY-MM-DD
                            val hasEvent = events.containsKey(dateKey)
                            val isToday  = date == today
                            val isSelected = date == selectedDate

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .padding(3.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> AccentViolet.copy(alpha = 0.7f)
                                            isToday    -> AccentViolet.copy(alpha = 0.2f)
                                            else       -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            isSelected -> AccentViolet
                                            isToday    -> AccentViolet.copy(alpha = 0.5f)
                                            hasEvent   -> AccentTeal.copy(alpha = 0.5f)
                                            else       -> Color.Transparent
                                        },
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        selectedDate = date
                                        editingText  = events[dateKey]?.text ?: ""
                                        showDialog   = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        dayOfMonth.toString(),
                                        color     = when {
                                            isSelected -> TextPrimary
                                            isToday    -> AccentViolet
                                            else       -> TextPrimary
                                        },
                                        fontSize  = 13.sp,
                                        fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (hasEvent) {
                                        Box(
                                            Modifier.size(4.dp).clip(CircleShape)
                                                .background(AccentTeal)
                                        )
                                    }
                                }
                            }
                        }
                        dayOfMonth++
                    }
                }
            }
        }

        WidJettDivider(modifier = Modifier.padding(vertical = 12.dp))

        // ── Selected day event preview ────────────────────────────────────────
        selectedDate?.let { date ->
            val key  = date.toString()
            val text = events[key]?.text
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text(
                    date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                    fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 16.sp
                )
                Spacer(Modifier.height(6.dp))
                if (text != null) {
                    Text(text, color = TextDim, fontSize = 14.sp)
                } else {
                    Text("No events. Tap the day to add one.", color = TextDim, fontSize = 13.sp)
                }
            }
        }
    }

    // ── Event edit dialog ─────────────────────────────────────────────────────
    if (showDialog && selectedDate != null) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = {
                Text(
                    selectedDate!!.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")),
                    color = TextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value         = editingText,
                    onValueChange = { editingText = it },
                    placeholder   = { Text("Event notes…", color = TextDim) },
                    modifier      = Modifier.fillMaxWidth().height(120.dp),
                    shape         = RoundedCornerShape(10.dp),
                    colors        = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor      = AccentViolet,
                        unfocusedBorderColor    = BorderColor,
                        focusedContainerColor   = SurfaceInput,
                        unfocusedContainerColor = SurfaceInput,
                        focusedTextColor        = TextPrimary,
                        unfocusedTextColor      = TextPrimary,
                        cursorColor             = AccentViolet
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val key = selectedDate!!.toString()
                    if (editingText.isBlank()) onDelete(key) else onSave(key, editingText.trim())
                    showDialog = false
                }) { Text("Save", color = AccentViolet) }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel", color = TextDim) }
            },
            containerColor = CardBg
        )
    }
}
