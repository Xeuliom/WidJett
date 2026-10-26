package com.widjett.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.FileTransfer
import com.widjett.app.TransferStatus
import com.widjett.app.TransferType
import com.widjett.app.data.SyncRepository
import com.widjett.app.ui.theme.*

@Composable
fun FileShareScreen(
    files: List<SyncRepository.SharedFile>,
    transfers: List<FileTransfer>,
    onDownload: (String) -> Unit,
    onUpload: (android.net.Uri) -> Unit = {},
    onUploadMultiple: (List<android.net.Uri>) -> Unit = { uris -> uris.forEach { onUpload(it) } },
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    syncStatus: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBg)
    ) {
        // ── Top Bar ─────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("File Share", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Transfer files with Desktop", color = TextDim, fontSize = 13.sp)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = AccentViolet)
            }
            SyncStatusChip(syncStatus)
        }

        WidJettDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Active / Recent Transfers ─────────────────────────────────────
            if (transfers.isNotEmpty()) {
                item {
                    SectionHeader("🔄  Recent Transfers")
                }
                items(transfers, key = { it.id }) { transfer ->
                    TransferRow(transfer)
                }
                item { WidJettDivider() }
            }

            // ── Files from PC ─────────────────────────────────────────────────
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader("💻  Shared from PC")
                    Text(
                        "${files.size} file(s)",
                        color = TextDim,
                        fontSize = 12.sp
                    )
                }
            }

            if (files.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardBg)
                            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No files shared from PC yet.\nDrop files into the PC widget to share them here.",
                            color = TextDim,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                    }
                }
            } else {
                items(files, key = { it.name }) { file ->
                    FileRow(file = file, onDownload = onDownload, transfers = transfers)
                }
            }

            // ── Send to PC section ───────────────────────────────────────────
            item {
                SectionHeader("📤  Send to PC")
            }
            item {
                val filePickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (!uris.isNullOrEmpty()) {
                        onUploadMultiple(uris)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardBg)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AccentButton(
                        text = "📤  Choose Files to Send",
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Select one or multiple files to send to your PC.\nOr use Android's native Share menu from any app (Gallery, Files) and select WidJett.",
                        color = TextDim,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

// ── Sub-components ─────────────────────────────────────────────────────────────

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        color = TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 4.dp)
    )
}

@Composable
private fun FileRow(
    file: SyncRepository.SharedFile,
    onDownload: (String) -> Unit,
    transfers: List<FileTransfer>
) {
    // Check if this file has an active or recent download in the transfers list
    val activeTransfer = transfers.firstOrNull {
        it.filename == file.name && it.type == TransferType.DOWNLOAD
    }
    val isDownloading = activeTransfer?.status == TransferStatus.IN_PROGRESS

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // File icon
        Text(fileEmoji(file.name), fontSize = 22.sp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                file.name,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(formatSize(file.size), color = TextDim, fontSize = 12.sp)
        }
        Spacer(Modifier.width(8.dp))
        if (isDownloading) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = AccentViolet,
                strokeWidth = 2.dp
            )
        } else {
            IconButton(
                onClick = { onDownload(file.name) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22C55E).copy(alpha = 0.15f))
            ) {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = "Download",
                    tint = Color(0xFF22C55E),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TransferRow(transfer: FileTransfer) {
    val (icon, label, color) = when {
        transfer.status == TransferStatus.IN_PROGRESS && transfer.type == TransferType.DOWNLOAD ->
            Triple("⬇️", "Downloading…", AccentTeal)
        transfer.status == TransferStatus.IN_PROGRESS && transfer.type == TransferType.UPLOAD ->
            Triple("⬆️", "Uploading…", AccentViolet)
        transfer.status == TransferStatus.SUCCESS && transfer.type == TransferType.DOWNLOAD ->
            Triple("✅", "Downloaded", Color(0xFF22C55E))
        transfer.status == TransferStatus.SUCCESS && transfer.type == TransferType.UPLOAD ->
            Triple("✅", "Sent to PC", Color(0xFF22C55E))
        transfer.status == TransferStatus.FAILED -> {
            val reason = transfer.errorMessage?.takeIf { it.isNotBlank() } ?: "Failed"
            Triple("❌", reason, Color(0xFFFF6B6B))
        }
        else -> Triple("•", "", TextDim)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.07f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 18.sp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                transfer.filename,
                color = TextPrimary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        if (transfer.status == TransferStatus.IN_PROGRESS) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = color,
                strokeWidth = 2.dp
            )
        }
    }
}

// ── Utilities ──────────────────────────────────────────────────────────────────

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${"%.1f".format(bytes / 1024.0)} KB"
    bytes < 1024 * 1024 * 1024 -> "${"%.1f".format(bytes / 1024.0 / 1024.0)} MB"
    else -> "${"%.1f".format(bytes / 1024.0 / 1024.0 / 1024.0)} GB"
}

private fun fileEmoji(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic" -> "🖼️"
        "mp4", "mkv", "avi", "mov", "webm" -> "🎬"
        "mp3", "aac", "flac", "ogg", "wav", "m4a" -> "🎵"
        "pdf" -> "📄"
        "doc", "docx" -> "📝"
        "xls", "xlsx" -> "📊"
        "ppt", "pptx" -> "📊"
        "zip", "rar", "7z", "tar", "gz" -> "📦"
        "apk" -> "📱"
        "txt", "md", "csv", "log" -> "📋"
        else -> "📁"
    }
}
