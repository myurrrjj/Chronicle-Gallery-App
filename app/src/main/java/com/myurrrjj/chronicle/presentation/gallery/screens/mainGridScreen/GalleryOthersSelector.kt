package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection

@Composable
fun GalleryOthersSelector(
    selected: OthersSelection, onSelectionChanged: (OthersSelection) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            FlowRow(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                maxItemsInEachRow = 2
            ) {
                OthersSelection.entries.forEach { selection ->
                    OthersSelectorItem(
                        selection = selection,
                        isSelected = selected == selection,
                        onClick = { onSelectionChanged(selection) })
                }
            }
        }
    }
}

@Composable
private fun OthersSelectorItem(
    selection: OthersSelection, isSelected: Boolean, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            colors.primary
        } else {
            Color.Transparent
        }, label = "SegmentContainerColor"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            colors.onPrimary
        } else {
            colors.onSurfaceVariant
        }, label = "SegmentContentColor"
    )

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .bouncyClick { onClick() }
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Text(
            text = selection.title,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
    }
}