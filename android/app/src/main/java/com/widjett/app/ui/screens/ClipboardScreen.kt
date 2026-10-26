package com.widjett.app.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.data.models.ClipboardEntry
import com.widjett.app.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun ClipboardScreen(
    entries: List<ClipboardEntry>,
    onAddEntry: (String) -> Unit,
    onDeleteEntry: (ClipboardEntry) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    syncStatus: String = "offline"
) {
    val clipManager  = LocalClipboardManager.current
    var inputText    by remember { mutableStateOf("") }
    var showConfirm  by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(DeepBg)
    ) {
        // ── Header ─────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF1A1030), DeepBg)))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
            }
            Text("📋  CLIPBOARD", style = MaterialTheme.typography.labelSmall, color = TextDim,
                 modifier = Modifier.weight(1f).padding(start = 4.dp))
            SyncStatusChip(syncStatus = syncStatus)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { showConfirm = true }) {
                Text("Clear all", color = DangerRed, fontSize = 13.sp)
            }
        }

        WidJettDivider()

        // ── Paste area ─────────────────────────────────────────────────────────
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Add clipboard item:", style = MaterialTheme.typography.bodyMedium, color = TextDim)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassTextField(
                    value         = inputText,
                    onValueChange = { inputText = it },
                    placeholder   = "Paste or type text to save…",
                    modifier      = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                // Paste from device clipboard
                IconButton(
                    onClick = {
                        val pasted = clipManager.getText()?.text ?: ""
                        if (pasted.isNotBlank()) inputText = pasted
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceInput)
                ) {
                    Icon(Icons.Default.ContentPaste, "Paste", tint = AccentViolet)
                }
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank()) { onAddEntry(inputText.trim()); inputText = "" }
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentViolet.copy(alpha = 0.85f))
                ) {
                    Icon(Icons.Default.Save, "Save", tint = TextPrimary)
                }
            }
        }

        WidJettDivider()

        // ── Saved list ─────────────────────────────────────────────────────────
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📋", fontSize = 48.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("No saved clips yet", color = TextDim)
                    Text("Paste something above to save it",
                         style = MaterialTheme.typography.bodyMedium, color = TextDim)
                }
            }
        } else {
            val now = Calendar.getInstance()
            val todayStart = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val yesterdayStart = todayStart - 86400000L

            val grouped = entries.groupBy {
                when {
                    it.timestamp >= todayStart -> "Today"
                    it.timestamp >= yesterdayStart -> "Yesterday"
                    else -> "Older"
                }
            }

            LazyColumn(contentPadding = PaddingValues(16.dp),
                       verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Today", "Yesterday", "Older").forEach { category ->
                    val catEntries = grouped[category]
                    if (!catEntries.isNullOrEmpty()) {
                        item {
                            Text(
                                text = category, 
                                style = MaterialTheme.typography.labelMedium, 
                                color = TextDim, 
                                modifier = Modifier.padding(top = if (category == "Today") 0.dp else 12.dp, bottom = 2.dp)
                            )
                        }
                        items(catEntries, key = { it.id }) { entry ->
                            ClipboardEntryRow(
                                entry     = entry,
                                onCopy    = { clipManager.setText(AnnotatedString(entry.text)) },
                                onDelete  = { onDeleteEntry(entry)  }
                            )
                        }
                    }
                }
            }
        }
    }

    // Clear all confirmation dialog
    if (showConfirm) {
        AlertDialog(
            onDismissRequest  = { showConfirm = false },
            title             = { Text("Clear all clips?", color = TextPrimary) },
            text              = { Text("This cannot be undone.", color = TextDim) },
            confirmButton     = {
                TextButton(onClick = { onClearAll(); showConfirm = false }) {
                    Text("Clear", color = DangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Cancel", color = TextDim) }
            },
            containerColor = CardBg
        )
    }
}

@Composable
private fun ClipboardEntryRow(
    entry   : ClipboardEntry,
    onCopy  : () -> Unit,
    onDelete: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("HH:mm  dd/MM", Locale.getDefault()) }
    var copied by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF14141F))
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.text.take(120).let { if (entry.text.length > 120) "$it…" else it },
                color     = TextPrimary,
                fontSize  = 13.sp,
                maxLines  = 3
            )
            Spacer(Modifier.height(4.dp))
            Text(
                fmt.format(Date(entry.timestamp)),
                style = MaterialTheme.typography.bodyMedium,
                color = TextDim,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = { onCopy(); copied = true },
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                "Copy",
                tint = if (copied) AccentTeal else TextDim,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(Icons.Default.DeleteOutline, "Delete",
                 tint = DangerRed.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        }
    }
}
