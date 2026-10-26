package com.widjett.app.ui.screens

import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.animation.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanOptions
import com.widjett.app.data.models.SyncConfig
import com.widjett.app.ui.theme.*

/**
 * QR scanning + manual pairing screen.
 * The user either scans the QR from the desktop WidJett "Pair Phone" dialog,
 * or enters the IP/token manually.
 */
@Composable
fun PairScreen(
    currentConfig: SyncConfig,
    onScanQr: () -> Unit,
    onManualPair: (ip: String, port: Int, token: String) -> Unit,
    onUnpair: () -> Unit,
    onBack: () -> Unit,
    isDiscovering: Boolean = false,
    onAutoDiscover: () -> Unit = {}
) {
    var showManual by remember { mutableStateOf(false) }
    var manualIp   by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("7788") }
    var manualToken by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBg)
            .verticalScroll(rememberScrollState())
    ) {
        // ── Header ─────────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF1A1230), DeepBg))
                )
                .padding(20.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Pair Desktop", fontSize = 22.sp,
                         fontWeight = FontWeight.Bold, color = TextPrimary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Connect to your PC so widgets sync over Wi-Fi",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextDim,
                    modifier = Modifier.padding(start = 48.dp)
                )
            }
        }

        WidJettDivider()
        Spacer(Modifier.height(24.dp))

        // ── Current status ─────────────────────────────────────────────────────
        if (currentConfig.isConfigured) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentTeal.copy(alpha = 0.12f))
                    .border(1.dp, AccentTeal.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✅", fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("Desktop Paired", fontWeight = FontWeight.Bold,
                             color = AccentTeal, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("${currentConfig.ip}:${currentConfig.port}",
                         style = MaterialTheme.typography.bodyMedium,
                         color = TextDim,
                         fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onUnpair,
                        border  = BorderStroke(1.dp, DangerRed.copy(alpha = 0.6f)),
                        colors  = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed)
                    ) {
                        Text("Unpair", color = DangerRed)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                AccentButton(
                    text = if (isDiscovering) "🔍  Discovering on Wi-Fi…" else "🔍  Auto-Discover Desktop",
                    onClick = onAutoDiscover,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDiscovering
                )
            }
            Spacer(Modifier.height(24.dp))
        }

        // ── QR Scan button ─────────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Large QR scan card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(AccentViolet.copy(alpha = 0.15f), Color(0xFF100E1E))
                        )
                    )
                    .border(1.dp, AccentViolet.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable(onClick = onScanQr)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📷", fontSize = 48.sp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Scan QR Code",
                        fontSize   = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color      = TextPrimary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "On your PC, open WidJett → Launcher\n→ \"Pair Phone\" and scan the QR",
                        style     = MaterialTheme.typography.bodyMedium,
                        color     = TextDim,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // Manual entry toggle
            TextButton(onClick = { showManual = !showManual }) {
                Text(
                    if (showManual) "Hide manual entry ▲" else "Enter details manually ▼",
                    color = AccentViolet, fontSize = 13.sp
                )
            }

            AnimatedVisibility(visible = showManual) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(8.dp))
                    GlassTextField(manualIp, { manualIp = it },
                        "Desktop IP (e.g. 192.168.1.10)")
                    Spacer(Modifier.height(8.dp))
                    GlassTextField(manualPort, { manualPort = it }, "Port (default: 7788)")
                    Spacer(Modifier.height(8.dp))
                    GlassTextField(manualToken, { manualToken = it }, "Pairing token")
                    Spacer(Modifier.height(14.dp))
                    AccentButton(
                        "Pair Manually",
                        onClick = {
                            onManualPair(
                                manualIp.trim(),
                                manualPort.trim().toIntOrNull() ?: 7788,
                                manualToken.trim()
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            // How it works info box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceInput)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Column {
                    Text("ℹ️  How it works", fontWeight = FontWeight.SemiBold,
                         color = TextPrimary, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    val steps = listOf(
                        "Your PC runs a tiny local server inside WidJett",
                        "No cloud or accounts needed — 100% private",
                        "Both devices must be on the same Wi-Fi",
                        "Data syncs every 15 min automatically"
                    )
                    steps.forEach { step ->
                        Row(modifier = Modifier.padding(vertical = 3.dp)) {
                            Text("•", color = AccentViolet, modifier = Modifier.width(16.dp))
                            Text(step, style = MaterialTheme.typography.bodyMedium, color = TextDim)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}
