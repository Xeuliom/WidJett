package com.widjett.app.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// ─── Typography ───────────────────────────────────────────────────────────────
val WidJettTypography = Typography(
    displayLarge  = TextStyle(fontWeight = FontWeight.Bold,   fontSize = 36.sp, color = TextPrimary),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold,   fontSize = 24.sp, color = TextPrimary),
    headlineMedium= TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = TextPrimary),
    titleLarge    = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = TextPrimary),
    titleMedium   = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, color = TextPrimary),
    bodyLarge     = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, color = TextPrimary),
    bodyMedium    = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, color = TextDim),
    labelSmall    = TextStyle(fontWeight = FontWeight.Medium, fontSize = 10.sp,
                              letterSpacing = 1.5.sp, color = TextDim),
)

// ─── Color scheme ─────────────────────────────────────────────────────────────
private val DarkColorScheme = darkColorScheme(
    primary          = AccentViolet,
    onPrimary        = TextPrimary,
    primaryContainer = HeaderBg,
    secondary        = AccentTeal,
    onSecondary      = DeepBg,
    tertiary         = AccentPink,
    background       = DeepBg,
    surface          = CardBg,
    surfaceVariant   = SurfaceCard,
    onBackground     = TextPrimary,
    onSurface        = TextPrimary,
    onSurfaceVariant = TextDim,
    outline          = BorderColor,
    error            = DangerRed,
)

// ─── Theme entry point ────────────────────────────────────────────────────────
@Composable
fun WidJettTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography  = WidJettTypography,
        content     = content
    )
}
