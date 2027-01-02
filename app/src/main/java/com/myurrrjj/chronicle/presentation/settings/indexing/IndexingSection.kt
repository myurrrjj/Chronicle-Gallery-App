package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingState
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.presentation.settings.SettingsBadge
import com.myurrrjj.chronicle.presentation.settings.SettingsGroupTitle
import com.myurrrjj.chronicle.presentation.settings.SettingsLink
import com.myurrrjj.chronicle.presentation.settings.settingsRowShape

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
        Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = "Indexing",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Runs on its own in small batches. Everything stays on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Surface(
                shape = settingsRowShape(first = true, last = false),
                color = MaterialTheme.colorScheme.surfaceContainer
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
                        })
                )
            }
            Surface(
                shape = settingsRowShape(first = false, last = true),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(Modifier.animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())) {
                    PipelineBlock(
                        progress = smartSearch,
                        title = "Smart Search",
                        icon = Icons.Rounded.AutoAwesome,
                        statusText = smartSearchStatus(
                            smartSearch,
                            semanticSearchEnabled,
                            modelReady
                        ),
                        enabled = semanticSearchEnabled,
                        now = now,
                        onToggleEnabled = onToggleSemanticSearch,
                        actions = listOf(
                            PipelineAction(
                                "Re-index everything",
                                Icons.Rounded.Refresh
                            ) {
                                pendingConfirm = ConfirmAction(
                                    title = "Re-index Smart Search?",
                                    message = "Everything Smart Search has read is deleted and read again from the start. Your photos are not touched.",
                                    onConfirm = onReindexSmartSearch
                                )
                            }, PipelineAction("Delete model and data", Icons.Rounded.Delete) {
                                pendingConfirm = ConfirmAction(
                                    title = "Delete the model and its data?",
                                    message = "This removes the 388 MB model and everything Smart Search has read. You can download it again later.",
                                    onConfirm = onDeleteSmartSearch
                                )
                            })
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
        }

        Column(Modifier.animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())) {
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
        }

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            SettingsGroupTitle("Automatic indexing")
            PreferenceRow(
                first = true,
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
                last = true,
                title = "Boost while charging",
                subtitle = "Runs the fast profile while plugged in, even with the screen on",
                checked = preferences.boostWhileCharging,
                onChange = onBoostWhileChargingChange
            )
        }

        Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            SettingsGroupTitle("Activity & help")
            SettingsLink(Icons.Rounded.History, "Indexing history", true, false, onOpenHistory)
            SettingsLink(Icons.Rounded.Info, "How indexing works", false, true, onOpenHowItWorks)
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
                }) { Text("Continue", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") }
            })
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
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsBadge(icon, active = enabled)
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            if (onToggleEnabled != null) {
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.semantics { contentDescription = title }
                )
            }
            PipelineOverflow(actions, title)
        }

        // Filenames and error messages can use the full width below the controls.
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled && progress.state == IndexingState.FAILED) colors.error
            else colors.onSurfaceVariant
        )
        val showBar = enabled && progress.total > 0 && progress.state in listOf(
            IndexingState.RUNNING, IndexingState.QUEUED, IndexingState.WAITING
        )
        if (showBar) {
            IndexingBar(
                fraction = progress.progressFraction,
                color = if (progress.superBoost) colors.tertiary else colors.primary
            )
            Text(
                text = "${formatCount(progress.processed)} of ${formatCount(progress.total)} items",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface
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
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IndexingBar(
    fraction: Float,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    boosted: Boolean = false
) {
    // Read the animated value inside the indicator, so sibling text never animates per item.
    val displayed = animateFloatAsState(
        targetValue = fraction,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Indexing progress"
    )
    if (boosted) {
        LinearWavyProgressIndicator(
            progress = { displayed.value },
            modifier = Modifier.fillMaxWidth(),
            color = color,
            trackColor = track
        )
    } else {
        LinearProgressIndicator(
            progress = { displayed.value },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = color,
            trackColor = track
        )
    }
}

@Composable
private fun PipelineOverflow(actions: List<PipelineAction>, title: String) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options for $title",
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
                    })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelDownloadBlock(
    download: ModelDownloadProgress,
    wifiOnly: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit
) {
    val downloading =
        download.status == ModelDownloadStatus.DOWNLOADING || download.status == ModelDownloadStatus.QUEUED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
            .padding(14.dp),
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
            IndexingBar(fraction = download.progressFraction)
            TextButton(onClick = onCancel) { Text("Cancel download") }
        } else {
            Text(
                text = if (download.status == ModelDownloadStatus.FAILED) {
                    download.error ?: "The download didn't finish."
                } else {
                    "Smart Search needs a one-time download of 388 MB."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (download.status == ModelDownloadStatus.FAILED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface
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
                Switch(
                    checked = wifiOnly,
                    onCheckedChange = onWifiOnlyChange,
                    modifier = Modifier.semantics { contentDescription = "Download only on Wi-Fi" }
                )
            }
            Button(
                onClick = onDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes()
            ) {
                Text("Download model", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SuperBoostRunningCard(
    people: IndexingProgress, smartSearch: IndexingProgress, onStop: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Super Boost is running",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "Keep Chronicle open. It stops when you leave.",
                style = MaterialTheme.typography.bodyMedium
            )
            SuperBoostLine(people, colors.onTertiaryContainer)
            SuperBoostLine(smartSearch, colors.onTertiaryContainer)
            FilledTonalButton(
                onClick = onStop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.onTertiaryContainer,
                    contentColor = colors.tertiaryContainer
                )
            ) { Text("Stop") }
        }
    }
}

@Composable
internal fun SuperBoostLine(progress: IndexingProgress, color: Color) {
    if (!progress.superBoost) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "${progress.pipeline.title} · ${formatCount(progress.processed)} of ${
                formatCount(
                    progress.total
                )
            }",
            style = MaterialTheme.typography.labelLarge,
            color = color
        )
        IndexingBar(
            fraction = progress.progressFraction,
            color = color,
            track = color.copy(alpha = 0.18f),
            boosted = true
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.tertiaryContainer)
            .bouncyClick(onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsBadge(icon, container = colors.tertiary, content = colors.onTertiary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onTertiaryContainer
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onTertiaryContainer
            )
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = colors.onTertiaryContainer)
    }
}

@Composable
private fun PreferenceRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    first: Boolean = false,
    last: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(settingsRowShape(first, last))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

private fun peopleStatus(progress: IndexingProgress): String = when (progress.state) {
    IndexingState.RUNNING -> progress.currentItem?.let { "Scanning $it" }
        ?: "Scanning your library…"

    IndexingState.QUEUED -> "Waiting to start"
    IndexingState.WAITING -> progress.message ?: "Will continue on its own"
    IndexingState.COMPLETED -> "All ${formatCount(progress.total)} items scanned · ${
        formatCount(
            progress.facesFound
        )
    } faces"

    IndexingState.FAILED -> progress.message ?: "Indexing stopped"
    IndexingState.IDLE -> if (progress.total > 0) "Not scanned yet" else "Waiting for your first photos"
}

private fun smartSearchStatus(
    progress: IndexingProgress, enabled: Boolean, modelReady: Boolean
): String = when {
    !enabled -> "Off"
    !modelReady -> "Needs the 388 MB model"
    progress.state == IndexingState.RUNNING -> progress.currentItem?.let { "Reading $it" }
        ?: "Reading your library…"

    progress.state == IndexingState.QUEUED -> "Waiting to start"
    progress.state == IndexingState.WAITING -> progress.message ?: "Will continue on its own"
    progress.state == IndexingState.COMPLETED -> "All ${formatCount(progress.total)} items are searchable"

    progress.state == IndexingState.FAILED -> progress.message ?: "Indexing stopped"
    else -> "Turned on · nothing read yet"
}