package com.myurrrjj.chronicle.presentation.gallery.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility as MotionVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun ContextualSelectionBar(
    selectedCount: Int,
    totalDisplayedCount: Int,
    isRangeSelectionEnabled: Boolean,
    rangeStartMediaId: Long?,
    onSelectAllClick: () -> Unit,
    onClearSelectionClick: () -> Unit,
    onToggleRangeSelection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allSelected =
        totalDisplayedCount > 0 &&
                selectedCount == totalDisplayedCount

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                TopAppBarDefaults.windowInsets.only(
                    WindowInsetsSides.Horizontal
                )
            )
            .padding(
                start = 16.dp,
                end = 16.dp,
                bottom = 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ToggleButton(
                checked = isRangeSelectionEnabled,
                onCheckedChange = {
                    onToggleRangeSelection()
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                AnimatedContent(
                    targetState = isRangeSelectionEnabled,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith
                                fadeOut(tween(120))
                    },
                    label = "RangeSelectionIcon"
                ) { enabled ->
                    Icon(
                        imageVector = if (enabled) {
                            Icons.Rounded.Check
                        } else {
                            Icons.Rounded.SelectAll
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = "Multiple Select",
                    fontWeight = FontWeight.SemiBold
                )
            }

            FilledTonalButton(
                onClick = if (allSelected) {
                    onClearSelectionClick
                } else {
                    onSelectAllClick
                },
                shapes = ButtonDefaults.shapes(),
                enabled = totalDisplayedCount > 0,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 120.dp)
            ) {
                Icon(
                    imageVector = if (allSelected) {
                        Icons.Rounded.Close
                    } else {
                        Icons.Rounded.SelectAll
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = if (allSelected) {
                        "Deselect all"
                    } else {
                        "Select all"
                    },
                    fontWeight = FontWeight.Medium
                )
            }
        }

        MotionVisibility(
            visible = isRangeSelectionEnabled,
            enter = expandVertically(
                expandFrom = Alignment.Top,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) + fadeIn(tween(220)),
            exit = shrinkVertically(
                shrinkTowards = Alignment.Top
            ) + fadeOut(tween(120))
        ) {
            AnimatedContent(
                targetState = rangeStartMediaId != null,
                transitionSpec = {
                    fadeIn(tween(220)) togetherWith
                            fadeOut(tween(120))
                },
                label = "RangeInstruction"
            ) { hasStart ->
                Text(
                    text = if (hasStart) {
                        "Tap an unselected item to complete the range."
                    } else {
                        "Tap an item to start a range."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        top = 4.dp,
                        start = 4.dp
                    )
                )
            }
        }
    }
}