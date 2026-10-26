package com.widjett.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.ui.theme.*
import com.widjett.app.data.models.Todo
import com.widjett.app.data.models.CalendarEvent
import com.widjett.app.data.models.AlarmItem
import com.widjett.app.data.models.Note
import com.widjett.app.data.models.PrayerTime
import java.time.LocalDate
import java.time.LocalTime

data class WidgetCard(
    val label: String,
    val emoji: String,
    val route: String,
    val accentColor: Color,
    val description: String
)

val ALL_WIDGETS = listOf(
    WidgetCard("Alarms",        "⏰", "timer",         AccentTeal,   "Alarms & countdown"),
    WidgetCard("To-Do",         "📝", "todo",          Color(0xFFF79C6A), "Tasks & checklists"),
    WidgetCard("Clipboard",     "📋", "clipboard",     Color(0xFFA78BFA), "Saved copied items"),
    WidgetCard("Smart Notes",   "📒", "notes",         AccentViolet, "Notes & ideas"),
    WidgetCard("Calendar",      "📅", "calendar",      Color(0xFF3B82F6), "Events & schedule"),
    WidgetCard("Prayer Times",  "🕌", "prayer",        Color(0xFF10B981), "Daily prayer times"),
    WidgetCard("File Share",    "📁", "fileshare",     Color(0xFF22C55E), "Transfer files to/from PC")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    todos: List<Todo> = emptyList(),
    calEvents: List<CalendarEvent> = emptyList(),
    alarms: List<AlarmItem> = emptyList(),
    prayerTimes: List<PrayerTime> = emptyList(),
    hijriDate: String = "",
    notes: List<Note> = emptyList(),
    onNavigate: (String) -> Unit,
    onPairClick: () -> Unit,
    syncConnected: Boolean,
    syncStatus: String = "offline"
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBg)
    ) {
        // ── Top bar ─────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(listOf(Color(0xFF18183A), DeepBg))
                )
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "WIDJETT",
                    fontSize    = 18.sp,
                    fontWeight  = FontWeight.ExtraBold,
                    letterSpacing = 3.sp,
                    color       = TextPrimary
                )
                Text(
                    "Your pocket hub",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextDim
                )
            }

            // Sync status chip
            SyncStatusChip(syncStatus = syncStatus)
            Spacer(Modifier.width(12.dp))

            // Pair button
            IconButton(
                onClick = onPairClick,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentViolet.copy(alpha = 0.15f))
                    .size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = "Pair Desktop",
                    tint = AccentViolet,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        WidJettDivider()

        // ── Widget grid & Agenda ──────────────────────────────────────────────────
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement   = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(span = { GridItemSpan(2) }) {
                AgendaSummarySection(todos, calEvents, alarms, prayerTimes, hijriDate, onNavigate)
            }
            items(ALL_WIDGETS) { widget ->
                WidgetTile(widget = widget, onClick = { onNavigate(widget.route) })
            }
        }
    }
}

@Composable
private fun WidgetTile(widget: WidgetCard, onClick: () -> Unit) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.1f)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (isHovered) widget.accentColor.copy(alpha = 0.18f) else Color(0xFF14141F),
                        Color(0xFF0E0E18)
                    )
                )
            )
            .border(
                1.dp,
                if (isHovered) widget.accentColor.copy(alpha = 0.6f) else BorderColor,
                RoundedCornerShape(20.dp)
            )
            .clickable(interactionSource = interactionSource,
                       indication = null,
                       onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(16.dp)
        ) {
            Text(widget.emoji, fontSize = 36.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                widget.label,
                fontSize   = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color      = TextPrimary,
                textAlign  = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                widget.description,
                style     = MaterialTheme.typography.bodyMedium,
                color     = TextDim,
                textAlign = TextAlign.Center,
                fontSize  = 11.sp
            )
        }
    }
}

// --- Agenda Dashboard ---------------------------------------------------------

@Composable
fun AgendaSummarySection(
    todos: List<Todo>,
    calEvents: List<CalendarEvent>,
    alarms: List<AlarmItem>,
    prayerTimes: List<PrayerTime>,
    hijriDate: String = "",
    onNavigate: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            "UPCOMING & TASKS",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = TextDim,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 12.dp, start = 4.dp)
        )

        // 1. Pending Tasks
        val allPendingTodos = todos.filter { !it.done && !it.deleted }
        val displayTodos = allPendingTodos.take(3)
        if (allPendingTodos.isNotEmpty()) {
            AgendaCard(
                icon = "📝",
                title = "To-Do (${allPendingTodos.size} pending)",
                color = Color(0xFFF79C6A),
                onClick = { onNavigate("todo") }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    displayTodos.forEach { t ->
                        Text("• ${t.title}", color = TextPrimary, fontSize = 14.sp, maxLines = 1)
                    }
                    if (allPendingTodos.size > 3) {
                        Text("+ ${allPendingTodos.size - 3} more", color = TextDim, fontSize = 12.sp)
                    }
                }
            }
        }

        // 2. Next Calendar Event
        val todayKey = LocalDate.now().toString()
        val todayEvent = calEvents.firstOrNull { it.dateKey == todayKey && it.text.isNotBlank() }
        if (todayEvent != null) {
            AgendaCard(
                icon = "📅",
                title = "Today's Event",
                color = Color(0xFF3B82F6),
                onClick = { onNavigate("calendar") }
            ) {
                Text(todayEvent.text, color = TextPrimary, fontSize = 14.sp, maxLines = 2)
            }
        }

        // 3. Next Prayer
        val now = LocalTime.now()
        val sortedPrayerTimes = prayerTimes.filter { it.time != null }.sortedBy { it.time }
        val isAfterLastPrayer = sortedPrayerTimes.isNotEmpty() && sortedPrayerTimes.none { it.time!! > now }
        val nextPrayer = sortedPrayerTimes.firstOrNull { it.time!! > now } ?: sortedPrayerTimes.firstOrNull()
        if (nextPrayer != null) {
            val prayerSubtitle = if (hijriDate.isNotBlank()) {
                "At ${nextPrayer.time?.toString()?.take(5) ?: "--:--"}  •  ☪ $hijriDate"
            } else {
                "At ${nextPrayer.time?.toString()?.take(5) ?: "--:--"}"
            }
            val titleText = if (isAfterLastPrayer) "Next Prayer: ${nextPrayer.name} (Tomorrow)" else "Next Prayer: ${nextPrayer.name}"
            AgendaCard(
                icon = "🕌",
                title = titleText,
                color = Color(0xFF10B981),
                onClick = { onNavigate("prayer") }
            ) {
                Text(prayerSubtitle, color = TextPrimary, fontSize = 14.sp)
            }
        }
        
        Spacer(Modifier.height(8.dp))
        WidJettDivider()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun AgendaCard(
    icon: String,
    title: String,
    color: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(icon, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Text(title, color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}


