package com.widjett.app.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Reusable frosted-glass card matching the desktop widget style */
@Composable
fun WidgetCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF14141F), Color(0xFF0E0E18))
                )
            )
            .border(
                width = 1.dp,
                color = BorderColor,
                shape = RoundedCornerShape(cornerRadius)
            )
            .padding(0.dp),
        content = content
    )
}

/** Title bar strip at the top of each card — matches desktop header gradient */
@Composable
fun CardHeader(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF1E1C34), Color(0xFF14141E))
                )
            )
            .border(
                width = 1.dp,
                color = BorderColor,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text  = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextDim
        )
        Row(content = actions)
    }
}

/** Pill-shaped accent button */
@Composable
fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = AccentViolet,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color.copy(alpha = 0.85f),
            disabledContainerColor = color.copy(alpha = 0.35f)
        )
    ) {
        Text(text, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Subtle glass input field */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value         = value,
        onValueChange = onValueChange,
        placeholder   = { Text(placeholder, color = TextDim) },
        modifier      = modifier.fillMaxWidth(),
        shape         = RoundedCornerShape(10.dp),
        colors        = OutlinedTextFieldDefaults.colors(
            focusedBorderColor   = AccentViolet,
            unfocusedBorderColor = BorderColor,
            focusedTextColor     = TextPrimary,
            unfocusedTextColor   = TextPrimary,
            cursorColor          = AccentViolet,
            focusedContainerColor   = SurfaceInput,
            unfocusedContainerColor = SurfaceInput,
        )
    )
}

/** Thin horizontal divider */
@Composable
fun WidJettDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier  = modifier,
        thickness = 1.dp,
        color     = BorderColor
    )
}

/**
 * A small status chip shown in screen headers.
 * syncStatus values: "syncing" | "ok" | "offline" | "idle"
 */
@Composable
fun SyncStatusChip(syncStatus: String, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "syncChip")

    // Pulsing alpha for the "syncing" state dot
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.3f,
        targetValue   = 1f,
        animationSpec = infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label         = "pulseAlpha"
    )

    val isPulsing = syncStatus == "syncing" || syncStatus == "reconnecting" || syncStatus == "discovering"
    val (dotColor, label) = when (syncStatus) {
        "syncing"                     -> Color(0xFFFBBF24) to "Syncing…"
        "reconnecting", "discovering" -> Color(0xFFFBBF24) to "Connecting…"
        "ok", "idle"                  -> Color(0xFF34D399) to "Synced"
        "offline"                     -> Color(0xFF6B7280) to "Offline"
        else                          -> if (syncStatus.isNotBlank() && syncStatus != "offline") Color(0xFF34D399) to "Synced" else Color(0xFF6B7280) to "Offline"
    }
    val alpha = if (isPulsing) pulseAlpha else 1f

    Row(
        modifier          = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(50))
                .background(dotColor.copy(alpha = alpha))
        )
        Text(
            label,
            fontSize = 11.sp,
            color    = dotColor.copy(alpha = alpha),
            style    = androidx.compose.material3.MaterialTheme.typography.labelSmall
        )
    }
}
