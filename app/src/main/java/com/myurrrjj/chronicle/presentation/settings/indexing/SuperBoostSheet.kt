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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuperBoostSheet(
    people: IndexingProgress,
    smartSearch: IndexingProgress,
    smartSearchReady: Boolean,
    running: Set<IndexingPipeline>,
    onStart: (Set<IndexingPipeline>) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val canBoostPeople = people.pending > 0
    val canBoostSmartSearch = smartSearchReady && smartSearch.pending > 0
    var selected by remember {
        mutableStateOf(
            buildSet {
                if (canBoostPeople) add(IndexingPipeline.PEOPLE)
                if (canBoostSmartSearch) add(IndexingPipeline.SMART_SEARCH)
            })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (running.isNotEmpty()) {
                Text(
                    text = "Super Boost is running",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Chronicle uses every CPU core and the GPU while this screen is open. The screen stays awake and the run stops when you leave.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SuperBoostSheetLine(people)
                SuperBoostSheetLine(smartSearch)
                FilledTonalButton(
                    onClick = onStop, modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) { Text("Stop") }
            } else {
                Text(
                    text = "Index now",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Super Boost finishes indexing at full speed instead of waiting for quiet moments. It uses every CPU core and the GPU, keeps the screen awake, and stops the moment you leave Chronicle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PipelineChoiceRow(
                    pipeline = IndexingPipeline.PEOPLE,
                    progress = people,
                    enabled = canBoostPeople,
                    selected = IndexingPipeline.PEOPLE in selected,
                    onToggle = {
                        selected = if (IndexingPipeline.PEOPLE in selected) {
                            selected - IndexingPipeline.PEOPLE
                        } else {
                            selected + IndexingPipeline.PEOPLE
                        }
                    })

                PipelineChoiceRow(
                    pipeline = IndexingPipeline.SMART_SEARCH,
                    progress = smartSearch,
                    enabled = canBoostSmartSearch,
                    selected = IndexingPipeline.SMART_SEARCH in selected,
                    onToggle = {
                        selected = if (IndexingPipeline.SMART_SEARCH in selected) {
                            selected - IndexingPipeline.SMART_SEARCH
                        } else {
                            selected + IndexingPipeline.SMART_SEARCH
                        }
                    })

                if (!canBoostPeople && !canBoostSmartSearch) {
                    Text(
                        text = "Nothing is waiting to be indexed right now.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = { onStart(selected) },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) { Text("Start indexing", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun PipelineChoiceRow(
    pipeline: IndexingPipeline,
    progress: IndexingProgress,
    enabled: Boolean,
    selected: Boolean,
    onToggle: () -> Unit
) {
    val highlighted = selected && enabled
    val container = if (highlighted) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurface

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = container,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .bouncyClick(enabled = enabled, onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = pipeline.icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pipeline.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = content
                )
                Text(
                    text = when {
                        !enabled && pipeline == IndexingPipeline.SMART_SEARCH -> "Not set up yet"
                        progress.pending == 0 -> "Everything is already indexed"
                        else -> "${formatCount(progress.pending)} items waiting"
                    }, style = MaterialTheme.typography.bodySmall, color = content
                )
            }
            Checkbox(
                checked = highlighted, onCheckedChange = { onToggle() }, enabled = enabled
            )
        }
    }
}

@Composable
private fun SuperBoostSheetLine(progress: IndexingProgress) {
    if (!progress.superBoost) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${progress.pipeline.title} · ${formatCount(progress.processed)} of ${
                formatCount(
                    progress.total
                )
            }",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LinearProgressIndicator(
            progress = { progress.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(100))
        )
    }
}