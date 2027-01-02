package com.myurrrjj.chronicle.presentation.settings.indexing

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.presentation.settings.SettingsBadge
import com.myurrrjj.chronicle.presentation.settings.settingsRowShape

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val isRunning = running.isNotEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())
            ) {
                if (isRunning) {
                    IndexingSheetHeader(
                        icon = Icons.Rounded.Bolt,
                        title = "Super Boost is running",
                        description = "Chronicle uses every CPU core and the GPU while this screen is open. The screen stays awake and the run stops when you leave."
                    )
                    if (people.superBoost || smartSearch.superBoost) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                    RoundedCornerShape(24.dp)
                                )
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            SuperBoostLine(people, MaterialTheme.colorScheme.onTertiaryContainer)
                            SuperBoostLine(
                                smartSearch,
                                MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                } else {
                    IndexingSheetHeader(
                        icon = Icons.Rounded.Bolt,
                        title = "Index now",
                        description = "Super Boost finishes indexing at full speed instead of waiting for quiet moments. It uses every CPU core and the GPU, keeps the screen awake, and stops the moment you leave Chronicle."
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
                    Spacer(Modifier.height(3.dp))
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
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                            text = "Nothing is waiting to be indexed right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (isRunning) {
                FilledTonalButton(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shapes = ButtonDefaults.shapes()
                ) { Text("Stop") }
            } else {
                Button(
                    onClick = { onStart(selected) },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    shapes = ButtonDefaults.shapes()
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
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (highlighted) colors.secondaryContainer else colors.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Selection background"
    )
    val content by animateColorAsState(
        when {
            highlighted -> colors.onSecondaryContainer
            !enabled -> colors.onSurfaceVariant
            else -> colors.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Selection text"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(
                settingsRowShape(
                    first = pipeline == IndexingPipeline.PEOPLE,
                    last = pipeline == IndexingPipeline.SMART_SEARCH
                )
            )
            .background(container)
            .toggleable(
                value = highlighted,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onToggle() }
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsBadge(
            pipeline.icon,
            active = highlighted,
            container = colors.secondary,
            content = colors.onSecondary
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = pipeline.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = content
            )
            Text(
                text = when {
                    !enabled && pipeline == IndexingPipeline.SMART_SEARCH -> "Not set up yet"
                    progress.pending == 0 -> "Everything is already indexed"
                    else -> "${formatCount(progress.pending)} items waiting"
                },
                style = MaterialTheme.typography.bodySmall,
                color = content
            )
        }
        Checkbox(checked = highlighted, onCheckedChange = null, enabled = enabled)
    }
}