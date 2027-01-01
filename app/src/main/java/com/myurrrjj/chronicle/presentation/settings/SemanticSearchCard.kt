package com.myurrrjj.chronicle.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.model.SemanticIndexingProgress
import com.myurrrjj.chronicle.domain.model.SemanticIndexingStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SemanticSearchCard(
    enabled: Boolean,
    download: ModelDownloadProgress,
    indexing: SemanticIndexingProgress,
    wifiOnly: Boolean,
    boostWhileCharging: Boolean,
    autoRunLog: String,
    onToggle: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onBoostChange: (Boolean) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReindex: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val downloaded = download.status == ModelDownloadStatus.DOWNLOADED
    val downloading = download.status == ModelDownloadStatus.DOWNLOADING ||
            download.status == ModelDownloadStatus.QUEUED

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Search",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Find photos by what they show, not just their name.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Switch(checked = enabled, onCheckedChange = onToggle)
            }

            Spacer(modifier = Modifier.height(16.dp))

            when {
                downloading -> {
                    Text(
                        text = if (download.status == ModelDownloadStatus.QUEUED) {
                            "Waiting to start the download."
                        } else {
                            "Downloading the model, ${(download.progressFraction * 100).toInt()}% done."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { download.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(100))
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onCancelDownload) { Text("Cancel download") }
                }

                !downloaded -> {
                    Text(
                        text = if (download.status == ModelDownloadStatus.FAILED) {
                            download.error ?: "The download didn't finish."
                        } else {
                            "Needs a one time download of 388 MB."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Download only on Wi-Fi",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Waits for Wi-Fi so it never uses mobile data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Switch(checked = wifiOnly, onCheckedChange = onWifiOnlyChange)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Download model", fontWeight = FontWeight.Bold)
                    }
                }

                else -> {
                    val running = indexing.status == SemanticIndexingStatus.RUNNING ||
                            indexing.status == SemanticIndexingStatus.PAUSING ||
                            indexing.status == SemanticIndexingStatus.QUEUED

                    Text(
                        text = when {
                            indexing.status == SemanticIndexingStatus.FAILED ->
                                indexing.message ?: "Indexing stopped."

                            running -> "Reading your library. ${indexing.processed} of ${indexing.total} done."
                            indexing.total > 0 && indexing.pending == 0 ->
                                "All ${indexing.total} items are ready."

                            indexing.total > 0 && indexing.processed > 0 ->
                                "Paused at ${indexing.processed} of ${indexing.total}."

                            else -> "The model is ready. Nothing has been read yet."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (indexing.total > 0 && indexing.pending > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { indexing.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(100))
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (enabled && running) {
                            FilledTonalButton(onClick = onPause) { Text("Pause") }
                        } else if (enabled && (indexing.pending > 0 || indexing.total == 0)) {
                            FilledTonalButton(onClick = onResume) {
                                Text(if (indexing.processed > 0) "Continue" else "Start indexing")
                            }
                        }
                        if (enabled) {
                            TextButton(onClick = onReindex) { Text("Re-index") }
                        }
                        TextButton(onClick = { confirmDelete = true }) { Text("Delete model") }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Boost CPU processing while charging",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Off by default. Uses extra CPU cores only when plugged in to finish indexing faster. Otherwise Chronicle runs quietly in small background bursts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Switch(checked = boostWhileCharging, onCheckedChange = onBoostChange)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Recent automatic runs",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = autoRunLog.ifBlank { "No automatic runs recorded yet." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the model?") },
            text = {
                Text("This removes the 388 MB model and everything Smart Search has read. You can download it again later.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep it") }
            }
        )
    }
}
