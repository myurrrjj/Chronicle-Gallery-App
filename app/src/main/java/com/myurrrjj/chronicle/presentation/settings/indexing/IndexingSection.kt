package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingState
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus

private data class PipelineAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

private data class ConfirmAction(
    val title: String,
    val message: String,
    val onConfirm: () -> Unit
)

@Composable
fun IndexingSection(
    people: IndexingProgress,
    smartSearch: IndexingProgress,
    modelDownload: ModelDownloadProgress,
    semanticSearchEnabled: Boolean,
    wifiOnly: Boolean,
    preferences: IndexingPreferences,
    superBoost: Set<IndexingPipeline>,
    onToggleSemanticSearch: (Boolean) -> Unit,
    onDownloadModel: () -> Unit,
    onCancelDownload: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onPauseOnLowBatteryChange: (Boolean) -> Unit,
    onPauseOnLowStorageChange: (Boolean) -> Unit,
    onBoostWhileChargingChange: (Boolean) -> Unit,
    onOpenSuperBoost: () -> Unit,
    onStopSuperBoost: () -> Unit,
    onOpenHowItWorks: () -> Unit,
    onOpenHistory: () -> Unit,
    onResetPeople: () -> Unit,
    onReindexSmartSearch: () -> Unit,
    onDeleteSmartSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val now = remember { System.currentTimeMillis() }
    val modelReady = modelDownload.status == ModelDownloadStatus.DOWNLOADED
    var pendingConfirm by remember { mutableStateOf<ConfirmAction?>(null) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = "Indexing",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Runs on its own in small batches. Everything stays on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                PipelineBlock(
                    progress = people,
                    title = "People",
                    icon = Icons.Rounded.Face,
                    statusText = peopleStatus(people),
                    enabled = true,
                    now = now,
                    actions = listOf(
                        PipelineAction("Reset face data", Icons.Rounded.Delete) {
                            pendingConfirm = ConfirmAction(
                                title = "Reset face data?",
                                message = "This deletes every face, every detected person and every saved face thumbnail. Your photos are not touched. Indexing starts again from zero.",
                                onConfirm = onResetPeople
                            )
                        }
                    )
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                PipelineBlock(
                    progress = smartSearch,
                    title = "Smart Search",
                    icon = Icons.Rounded.AutoAwesome,
                    statusText = smartSearchStatus(smartSearch, semanticSearchEnabled, modelReady),
                    enabled = semanticSearchEnabled,
                    now = now,
                    onToggleEnabled = onToggleSemanticSearch,
                    actions = listOf(
                        PipelineAction("Re-index everything", Icons.Rounded.Refresh) {
                            pendingConfirm = ConfirmAction(
                                title = "Re-index Smart Search?",
                                message = "Everything Smart Search has read is deleted and read again from the start. Your photos are not touched.",
                                onConfirm = onReindexSmartSearch
                            )
                        },
                        PipelineAction("Delete model and data", Icons.Rounded.Delete) {
                            pendingConfirm = ConfirmAction(
                                title = "Delete the model and its data?",
                                message = "This removes the 388 MB model and everything Smart Search has read. You can download it again later.",
                                onConfirm = onDeleteSmartSearch
                            )
                        }
                    )
                )

                if (semanticSearchEnabled && !modelReady) {
                    ModelDownloadBlock(
                        download = modelDownload,
                        wifiOnly = wifiOnly,
                        onDownload = onDownloadModel,
                        onCancel = onCancelDownload,
                        onWifiOnlyChange = onWifiOnlyChange
                    )
                }
            }
        }

        if (superBoost.isNotEmpty()) {
            SuperBoostRunningCard(people, smartSearch, onStopSuperBoost)
        } else {
            ActionRow(
                icon = Icons.Rounded.Bolt,
                title = "Index now",
                subtitle = "Super Boost runs at full speed while Chronicle stays open",
                onClick = onOpenSuperBoost
            )
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                PreferenceRow(
                    title = "Pause when battery is low",
                    subtitle = "Stops until the phone has enough charge",
                    checked = preferences.pauseOnLowBattery,
                    onChange = onPauseOnLowBatteryChange
                )
                PreferenceRow(
                    title = "Pause when storage is low",
                    subtitle = "Stops when the phone is short on space",
                    checked = preferences.pauseOnLowStorage,
                    onChange = onPauseOnLowStorageChange
                )
                PreferenceRow(
                    title = "Boost while charging",
                    subtitle = "Uses more CPU cores, but only while plugged in",
                    checked = preferences.boostWhileCharging,
                    onChange = onBoostWhileChargingChange
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                LinkRow(Icons.Rounded.Info, "How indexing works", onOpenHowItWorks)
                LinkRow(Icons.Rounded.History, "Indexing history", onOpenHistory)
            }
        }
    }

    pendingConfirm?.let { confirm ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(confirm.title) },
            text = { Text(confirm.message) },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    confirm.onConfirm()
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PipelineBlock(
    progress: IndexingProgress,
    title: String,
    icon: ImageVector,
    statusText: String,
    enabled: Boolean,
    now: Long,
    actions: List<PipelineAction>,
    onToggleEnabled: ((Boolean) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (enabled) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onToggleEnabled != null) {
                Switch(checked = enabled, onCheckedChange = onToggleEnabled)
            }
            PipelineOverflow(actions)
        }

        val showBar = enabled && progress.total > 0 &&
                progress.state in listOf(
            IndexingState.RUNNING,
            IndexingState.QUEUED,
            IndexingState.WAITING
        )
        if (showBar) {
            LinearProgressIndicator(
                progress = { progress.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(100)),
                color = if (progress.superBoost) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Text(
                text = "${formatCount(progress.processed)} of ${formatCount(progress.total)} items",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (enabled) {
            progress.lastRun?.let { run ->
                Text(
                    text = "Last run ${
                        relativeTime(
                            run.endedAtMs,
                            now
                        )
                    } · ${formatCount(run.processed)} items",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PipelineOverflow(actions: List<PipelineAction>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    onClick = {
                        expanded = false
                        action.onClick()
                    }
                )
            }
        }
    }
}

@Composable
private fun ModelDownloadBlock(
    download: ModelDownloadProgress,
    wifiOnly: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit
) {
    val downloading = download.status == ModelDownloadStatus.DOWNLOADING ||
            download.status == ModelDownloadStatus.QUEUED

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (downloading) {
                Text(
                    text = if (download.status == ModelDownloadStatus.QUEUED) {
                        "Waiting to start the download."
                    } else {
                        "Downloading the model, ${(download.progressFraction * 100).toInt()}% done."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LinearProgressIndicator(
                    progress = { download.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(100))
                )
                TextButton(onClick = onCancel) { Text("Cancel download") }
            } else {
                Text(
                    text = if (download.status == ModelDownloadStatus.FAILED) {
                        download.error ?: "The download didn't finish."
                    } else {
                        "Smart Search needs a one-time download of 388 MB."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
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
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = wifiOnly, onCheckedChange = onWifiOnlyChange)
                }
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
        }
    }
}

@Composable
private fun SuperBoostRunningCard(
    people: IndexingProgress,
    smartSearch: IndexingProgress,
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Super Boost is running",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "Keep Chronicle open. It stops when you leave.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                FilledTonalButton(onClick = onStop) { Text("Stop") }
            }
            SuperBoostLine(people)
            SuperBoostLine(smartSearch)
        }
    }
}

@Composable
private fun SuperBoostLine(progress: IndexingProgress) {
    if (!progress.superBoost) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${progress.pipeline.title} · ${formatCount(progress.processed)} of ${
                formatCount(
                    progress.total
                )
            }",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer
        )
        LinearProgressIndicator(
            progress = { progress.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(100)),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.2f)
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .bouncyClick(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PreferenceRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .bouncyClick { onChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .bouncyClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun peopleStatus(progress: IndexingProgress): String = when (progress.state) {
    IndexingState.RUNNING -> progress.currentItem?.let { "Scanning $it" }
        ?: "Scanning your library…"

    IndexingState.QUEUED -> "Waiting to start"
    IndexingState.WAITING -> progress.message ?: "Will continue on its own"
    IndexingState.COMPLETED ->
        "All ${formatCount(progress.total)} items scanned · ${formatCount(progress.facesFound)} faces"

    IndexingState.FAILED -> progress.message ?: "Indexing stopped"
    IndexingState.IDLE -> if (progress.total > 0) "Not scanned yet" else "Waiting for your first photos"
}

private fun smartSearchStatus(
    progress: IndexingProgress,
    enabled: Boolean,
    modelReady: Boolean
): String = when {
    !enabled -> "Off"
    !modelReady -> "Needs the 388 MB model"
    progress.state == IndexingState.RUNNING ->
        progress.currentItem?.let { "Reading $it" } ?: "Reading your library…"

    progress.state == IndexingState.QUEUED -> "Waiting to start"
    progress.state == IndexingState.WAITING -> progress.message ?: "Will continue on its own"
    progress.state == IndexingState.COMPLETED ->
        "All ${formatCount(progress.total)} items are searchable"

    progress.state == IndexingState.FAILED -> progress.message ?: "Indexing stopped"
    else -> "Turned on · nothing read yet"
}