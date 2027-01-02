package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.IndexingOutcome
import com.myurrrjj.chronicle.domain.model.IndexingRun
import com.myurrrjj.chronicle.presentation.settings.SettingsBadge
import com.myurrrjj.chronicle.presentation.settings.SettingsGroupTitle
import com.myurrrjj.chronicle.presentation.settings.settingsRowShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IndexingHistorySheet(
    runs: List<IndexingRun>,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmClear by remember { mutableStateOf(false) }
    val now = remember { System.currentTimeMillis() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            item(key = "history_heading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Indexing history",
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (runs.isEmpty()) "Nothing recorded yet"
                            else "Last ${runs.size} runs on this phone",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (runs.isNotEmpty()) {
                        TextButton(onClick = { confirmClear = true }) {
                            Text("Clear", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            if (runs.isEmpty()) {
                item(key = "history_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(24.dp)
                            )
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SettingsBadge(Icons.Rounded.History)
                        Text(
                            text = "No runs yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Chronicle logs every automatic and Super Boost run here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val grouped = runs.groupBy { dayLabel(it.startedAtMs, now) }
                grouped.forEach { (day, dayRuns) ->
                    item(key = "day_$day") {
                        Column(Modifier.padding(top = 12.dp)) { SettingsGroupTitle(day) }
                    }
                    itemsIndexed(
                        dayRuns,
                        key = { _, run -> "${run.pipeline.name}_${run.id}" }) { index, run ->
                        HistoryRow(
                            run = run,
                            first = index == 0,
                            last = index == dayRuns.lastIndex,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear indexing history?") },
            text = {
                Text("This only removes the log. Your photos and everything already indexed stay as they are.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Keep it") }
            }
        )
    }
}

@Composable
private fun HistoryRow(run: IndexingRun, first: Boolean, last: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val (badge, ink) = when (run.outcome) {
        IndexingOutcome.COMPLETED -> colors.primaryContainer to colors.onPrimaryContainer
        IndexingOutcome.PARTIAL -> colors.tertiaryContainer to colors.onTertiaryContainer
        IndexingOutcome.CANCELLED -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        IndexingOutcome.FAILED -> colors.errorContainer to colors.onErrorContainer
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerHigh, settingsRowShape(first, last))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(run.pipeline.icon, null, Modifier.size(20.dp), tint = colors.primary)
                Text(
                    text = run.pipeline.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
            Text(
                text = run.outcome.label(),
                modifier = Modifier
                    .background(badge, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ink
            )
        }
        Text(
            text = "${formatClock(run.startedAtMs)} · ${formatDuration(run.durationMs)} · ${
                formatCount(
                    run.processed
                )
            } items",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface
        )
        Text(
            text = run.trigger.label + (run.note?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
    }
}