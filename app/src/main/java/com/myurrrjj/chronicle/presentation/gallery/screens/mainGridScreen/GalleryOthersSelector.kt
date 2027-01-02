package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GalleryOthersSelector(
    selected: OthersSelection, onSelectionChanged: (OthersSelection) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
        ) {
            val entries = OthersSelection.entries
            val gap = ButtonGroupDefaults.ConnectedSpaceBetween
            val labelStyle =
                MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            val measurer = rememberTextMeasurer()
            val width = (maxWidth - gap * (entries.size - 1)) / entries.size
            // Only decorative icons yield space to a long label or larger system text.
            val showIcons = with(LocalDensity.current) {
                entries.all {
                    val label = measurer.measure(it.title, style = labelStyle, softWrap = false)
                    label.size.width.toDp() + 20.dp + 8.dp + 20.dp <= width
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                entries.forEachIndexed { index, selection ->
                    val isSelected = selected == selection
                    ToggleButton(
                        checked = isSelected,
                        onCheckedChange = { onSelectionChanged(selection) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 48.dp)
                            .semantics {
                                role = Role.Tab
                                this.selected = isSelected
                            },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        colors = ToggleButtonDefaults.toggleButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primary,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        if (showIcons) {
                            val icon = when {
                                selection == OthersSelection.PEOPLE -> Icons.Rounded.Face
                                selection == OthersSelection.FAVOURITES -> Icons.Rounded.Favorite
                                else -> null
                            }
                            if (icon != null) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                        Text(selection.title, style = labelStyle, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}