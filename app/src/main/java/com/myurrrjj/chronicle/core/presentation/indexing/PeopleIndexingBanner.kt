package com.myurrrjj.chronicle.core.presentation.indexing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingState

@Composable
fun PeopleIndexingBanner(
    progress: IndexingProgress,
    onIndexNow: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (progress.state == IndexingState.IDLE && progress.total == 0) return

    val showProgress = progress.total > 0 && progress.pending > 0

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Face,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bannerTitle(progress),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = bannerSubtitle(progress),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (progress.superBoost) {
                    FilledTonalButton(
                        onClick = onStop,
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) { Text("Stop") }
                } else if (progress.pending > 0 && !progress.isBusy) {
                    FilledTonalButton(
                        onClick = onIndexNow,
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) { Text("Index now") }
                }
            }

            if (showProgress) {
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
            }
        }
    }
}

private fun bannerTitle(progress: IndexingProgress): String = when (progress.state) {
    IndexingState.RUNNING ->
        if (progress.superBoost) "Super Boost · finding people" else "Finding people…"

    IndexingState.QUEUED -> "Waiting to scan"
    IndexingState.WAITING -> "Finding people"
    IndexingState.COMPLETED -> "People are ready"
    IndexingState.FAILED -> "Face scan stopped"
    IndexingState.IDLE -> "Find People"
}

private fun bannerSubtitle(progress: IndexingProgress): String = when (progress.state) {
    IndexingState.RUNNING -> "${progress.processed} of ${progress.total} items"
    IndexingState.QUEUED -> "Will start when your phone is free"
    IndexingState.WAITING -> progress.message ?: "Will continue on its own"
    IndexingState.COMPLETED -> "${progress.facesFound} faces in ${progress.total} items"
    IndexingState.FAILED -> progress.message ?: "It will try again later"
    IndexingState.IDLE -> "Chronicle scans on this phone, in the background"
}