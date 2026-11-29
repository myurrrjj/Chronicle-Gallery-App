package com.myurrrjj.chronicle.core.presentation.indexing

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.FaceIndexingStatus
import java.text.NumberFormat

@Composable
fun FaceIndexingProgressCard(
    progress: FaceIndexingProgress,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onForceStop: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!progress.isVisible) return

    var showResetDialog by remember { mutableStateOf(false) }
    var showStopDialog by remember { mutableStateOf(false) }

    val numberFormat = remember { NumberFormat.getIntegerInstance() }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset face index?") },
            text = {
                Text(
                    "This deletes every face, every detected person, and every " + "saved face thumbnail. Your photos are not touched. " + "Indexing will have to start again from zero."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog = false
                    onReset()
                }) {
                    Text("Reset", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            })
    }

    if (showStopDialog) {
        AlertDialog(
            onDismissRequest = { showStopDialog = false },
            title = { Text("Stop immediately?") },
            text = {
                Text(
                    "Pause is the safe option — it finishes the current batch first. " + "Stopping now throws away the batch in progress. Nothing is " + "corrupted, but those photos will be scanned again later."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showStopDialog = false
                    onForceStop()
                }) {
                    Text("Stop now", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopDialog = false }) { Text("Keep going") }
            })
    }


    val isCompleted = progress.status == FaceIndexingStatus.COMPLETED

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = 4.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCompleted) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = if (isCompleted) {
                        "${numberFormat.format(progress.processed)} photos indexed"
                    } else {
                        statusTitle(progress)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = if (isCompleted) 8.dp else 0.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                if (progress.canPause) {
                    IconButton(onClick = onPause) {
                        Icon(
                            Icons.Rounded.Pause,
                            contentDescription = "Pause indexing"
                        )
                    }
                }

                if (progress.canResume) {
                    IconButton(onClick = onResume) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "Resume indexing"
                        )
                    }
                }

                if (progress.isBusy) {
                    IconButton(
                        onClick = { showStopDialog = true }
                    ) {
                        Icon(
                            Icons.Rounded.Stop,
                            contentDescription = "Stop indexing",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }

                IconButton(
                    onClick = { showResetDialog = true }
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Reset face index",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (!isCompleted) {
                if (
                    progress.total <= 0 ||
                    progress.status == FaceIndexingStatus.QUEUED
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }

                Text(
                    text = "${numberFormat.format(progress.processed)} / " +
                            "${numberFormat.format(progress.total)} photos · " +
                            "${numberFormat.format(progress.facesFound)} faces · " +
                            "${progress.percentage}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (
                    progress.status == FaceIndexingStatus.FAILED ||
                    progress.status == FaceIndexingStatus.QUEUED ||
                    progress.status == FaceIndexingStatus.PAUSING
                ) {
                    statusSubtitle(progress)?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }

}

private fun statusTitle(progress: FaceIndexingProgress): String = when (progress.status) {
    FaceIndexingStatus.IDLE -> "Face indexing"
    FaceIndexingStatus.QUEUED -> "Waiting to start"
    FaceIndexingStatus.RUNNING -> "Finding people…"
    FaceIndexingStatus.PAUSING -> "Pausing…"
    FaceIndexingStatus.PAUSED -> "Paused"
    FaceIndexingStatus.COMPLETED -> "All photos indexed"
    FaceIndexingStatus.FAILED -> "Indexing stopped"
}

private fun statusSubtitle(progress: FaceIndexingProgress): String? = when (progress.status) {
    FaceIndexingStatus.RUNNING -> progress.currentItem?.let { "Scanning $it" }
    FaceIndexingStatus.PAUSING -> progress.message ?: "Finishing the current batch…"
    FaceIndexingStatus.PAUSED -> "${progress.pending} photos left. Resume whenever you like — nothing is lost."
    FaceIndexingStatus.QUEUED -> progress.message ?: "Waiting for the device to be ready"
    FaceIndexingStatus.COMPLETED -> null
    FaceIndexingStatus.FAILED -> progress.message ?: "Tap Resume to continue."
    FaceIndexingStatus.IDLE -> null
}