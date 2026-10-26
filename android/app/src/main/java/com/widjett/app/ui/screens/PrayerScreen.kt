package com.widjett.app.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.ui.theme.*
import com.widjett.app.data.models.PrayerTime
import kotlinx.coroutines.delay
import java.time.LocalTime


@Composable
fun PrayerScreen(
    city:         String,
    prayerTimes:  List<PrayerTime>,
    hijriDate:    String = "",
    onCityChange: (String) -> Unit,
    onFetchTimes: () -> Unit,
    onBack:       () -> Unit
) {
    var now    by remember { mutableStateOf(LocalTime.now()) }
    var cityInput by remember { mutableStateOf(city) }
    var showCityDialog by remember { mutableStateOf(false) }

    // Clock tick
    LaunchedEffect(Unit) {
        while (true) { delay(1000); now = LocalTime.now() }
    }

    // Fetch times when this screen opens (or city changes) if not loaded yet
    LaunchedEffect(city) {
        if (city.isNotBlank()) onFetchTimes()
    }

    // Find next and current prayer
    val sortedTimes = prayerTimes.filter { it.time != null }.sortedBy { it.time }
    val isAfterLastPrayer = sortedTimes.isNotEmpty() && sortedTimes.none { it.time!! > now }
    val nextPrayer  = sortedTimes.firstOrNull { it.time!! > now } ?: sortedTimes.firstOrNull()
    val currentPrayer = if (isAfterLastPrayer) {
        sortedTimes.lastOrNull()
    } else if (nextPrayer != null) {
        val idx = sortedTimes.indexOf(nextPrayer)
        if (idx > 0) sortedTimes[idx - 1] else sortedTimes.lastOrNull()
    } else null

    // Countdown to next prayer (handles overnight wrap-around to tomorrow's Fajr)
    val countdown = nextPrayer?.time?.let { target ->
        val diffSec = if (target > now) {
            target.toSecondOfDay() - now.toSecondOfDay()
        } else {
            86400 - now.toSecondOfDay() + target.toSecondOfDay()
        }
        val h = diffSec / 3600; val m = (diffSec % 3600) / 60; val s = diffSec % 60
        if (h > 0) "${h}h ${m}m" else "${m}m ${s}s"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A1A10), DeepBg))
            )
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
            }
            Text("🕌  PRAYER TIMES", style = MaterialTheme.typography.labelSmall, color = TextDim,
                 modifier = Modifier.weight(1f))
            IconButton(onClick = { showCityDialog = true }) {
                Icon(Icons.Default.LocationOn, "Change city", tint = TextDim)
            }
        }

        WidJettDivider()

        // City + countdown card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF10B981).copy(alpha = 0.1f))
                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(city.ifBlank { "City not set" }, fontSize = 20.sp,
                 fontWeight = FontWeight.Bold, color = TextPrimary)
            if (hijriDate.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "☪ $hijriDate",
                    fontSize = 13.sp,
                    color = Color(0xFF10B981),
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(8.dp))
            if (nextPrayer != null && countdown != null) {
                val label = if (isAfterLastPrayer) "Next: ${nextPrayer.name} (Tomorrow)" else "Next: ${nextPrayer.name}"
                Text(label, color = Color(0xFF10B981),
                     fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(countdown, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                     color = TextPrimary, letterSpacing = (-0.5).sp)
            } else {
                Text("No prayer times loaded", color = TextDim, fontSize = 13.sp)
                Text("Open WidJett desktop and sync", color = TextDim,
                     style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(12.dp))

        // Prayer cards list
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            sortedTimes.forEach { prayer ->
                val isCurrent = prayer == currentPrayer
                val isNext    = prayer == nextPrayer
                val accent    = Color(0xFF10B981)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isCurrent) accent.copy(alpha = 0.18f) else SurfaceInput
                        )
                        .border(
                            1.dp,
                            when {
                                isCurrent -> accent.copy(alpha = 0.6f)
                                isNext    -> AccentViolet.copy(alpha = 0.5f)
                                else      -> BorderColor
                            },
                            RoundedCornerShape(14.dp)
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(prayer.name, fontWeight = FontWeight.SemiBold,
                             color = if (isCurrent) TextPrimary else TextPrimary,
                             fontSize = 16.sp)
                        if (isCurrent) {
                            Spacer(Modifier.width(8.dp))
                            Text("NOW", fontSize = 10.sp, color = accent,
                                 fontWeight = FontWeight.Bold,
                                 modifier = Modifier
                                     .clip(RoundedCornerShape(6.dp))
                                     .background(accent.copy(alpha = 0.2f))
                                     .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        } else if (isNext) {
                            Spacer(Modifier.width(8.dp))
                            Text("NEXT", fontSize = 10.sp, color = AccentViolet,
                                 fontWeight = FontWeight.Bold,
                                 modifier = Modifier
                                     .clip(RoundedCornerShape(6.dp))
                                     .background(AccentViolet.copy(alpha = 0.2f))
                                     .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        prayer.time?.toString()?.take(5) ?: "--:--",
                        fontSize   = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color      = if (isCurrent) accent else TextPrimary
                    )
                }
            }
        }
    }

    if (showCityDialog) {
        AlertDialog(
            onDismissRequest = { showCityDialog = false },
            title = { Text("Change City", color = TextPrimary) },
            text = {
                GlassTextField(cityInput, { cityInput = it }, "e.g. London, UK")
            },
            confirmButton = {
                TextButton(onClick = {
                    onCityChange(cityInput.trim())
                    showCityDialog = false
                }) { Text("Save", color = AccentViolet) }
            },
            dismissButton = {
                TextButton(onClick = { showCityDialog = false }) { Text("Cancel", color = TextDim) }
            },
            containerColor = CardBg
        )
    }
}
