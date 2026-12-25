package com.netscope.watcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscope.watcher.domain.model.DownloadProgress
import com.netscope.watcher.domain.util.ByteFormatter

/**
 * In-app release prompt. Shown when the public release feed advertises a newer
 * version than the installed build; "Update" downloads the signed APK (with
 * live file size, percentage, and estimated remaining time) and hands it to
 * the system package installer.
 */
@Composable
fun UpdateAvailableDialog(
    versionName: String,
    notes: String,
    apkSizeBytes: Long? = null,
    isDownloading: Boolean,
    isDownloaded: Boolean = false,
    downloadProgress: DownloadProgress? = null,
    error: String?,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit
) {
    val sizeSuffix = apkSizeBytes?.takeIf { it > 0L }
        ?.let { " (${ByteFormatter.formatBytes(it)})" }
        .orEmpty()

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (isDownloaded) "Update ready to install" else "Update available",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isDownloaded) {
                        "NetScope $versionName$sizeSuffix is saved on this device. " +
                            "Install it now or later without downloading it again."
                    } else {
                        "NetScope $versionName$sizeSuffix is ready to install."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (notes.isNotBlank()) {
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    )
                }
                if (isDownloading) {
                    val progress = downloadProgress
                    val fraction = progress?.fraction
                    val downloadedText = ByteFormatter.formatBytes(progress?.downloadedBytes ?: 0L)
                    val totalBytes = progress?.totalBytes?.takeIf { it > 0L } ?: apkSizeBytes?.takeIf { it > 0L }
                    val sizeLine = if (totalBytes != null) {
                        "$downloadedText / ${ByteFormatter.formatBytes(totalBytes)}"
                    } else {
                        "$downloadedText downloaded"
                    }
                    val percentText = progress?.percent?.let { "$it%" } ?: "…"
                    val etaText = when {
                        progress?.etaMillis == 0L -> "Finishing…"
                        progress?.etaMillis != null -> {
                            val speedSuffix = if (progress.bytesPerSecond > 0L) {
                                " • ${ByteFormatter.formatSpeed(progress.bytesPerSecond)}"
                            } else {
                                ""
                            }
                            "Est. remaining: ${ByteFormatter.formatDuration(progress.etaMillis)}$speedSuffix"
                        }
                        else -> "Calculating time remaining…"
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sizeLine,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = percentText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Text(
                            text = etaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isDownloading,
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp)),
                onClick = onUpdate
            ) {
                Text(
                    when {
                        isDownloaded -> "Install"
                        error != null -> "Retry"
                        else -> "Update"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isDownloading,
                modifier = Modifier.netScopeFocusRing(RoundedCornerShape(20.dp)),
                onClick = onDismiss
            ) {
                Text("Later")
            }
        }
    )
}
