package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.presentation.gallery.components.ContextualSelectionBar
import com.myurrrjj.chronicle.presentation.gallery.components.GalleryTopBar
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryTopAppBar(
    selectionMode: Boolean,
    selectedMediaCount: Int,
    totalDisplayedCount: Int,
    mediaCount: Int,
    isRangeSelectionEnabled: Boolean,
    rangeStartMediaId: Long?,
    scrollBehaviour: TopAppBarScrollBehavior,
    onSelectionControlsHeightChanged: (Int) -> Unit,
    onEvent: (GalleryEvent) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val animatedMediaCount by animateIntAsState(
        targetValue = mediaCount,
        animationSpec = tween(250),
        label = "MediaCount"
    )
    val motion = MotionScheme.expressive()
    val corner by animateDpAsState(
        targetValue = if (selectionMode) 28.dp else 20.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "Gallery bar corners"
    )
    val containerColor by animateColorAsState(
        targetValue = if (selectionMode) {
            lerp(colors.surfaceContainerHigh, colors.primaryContainer, 0.35f)
        } else {
            colors.surfaceContainerLow
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "TopBarContainerColor"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            bottomStart = corner,
            bottomEnd = corner
        ),
        color = containerColor,
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            GalleryTopBar(
                mediaCount = animatedMediaCount,
                selectionMode = selectionMode,
                selectedCount = selectedMediaCount,
                totalDisplayedCount = totalDisplayedCount,
                scrollBehaviour = scrollBehaviour,
                onCloseSelection = {
                    onEvent(GalleryEvent.ExitSelectionMode)
                },
                onMapClicked = {
                    onEvent(GalleryEvent.NavigateToPhotoMap)
                },
                onSearchClick = {
                    onEvent(GalleryEvent.OnSearchClicked)
                },
                onSettingsClick = {
                    onEvent(GalleryEvent.OnSettingsClicked)
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged {
                        onSelectionControlsHeightChanged(it.height)
                    }
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = selectionMode,
                    enter = expandVertically(
                        expandFrom = Alignment.Top,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    ) + fadeIn(
                        animationSpec = tween(
                            durationMillis = 220,
                            delayMillis = 60
                        )
                    ),
                    exit = shrinkVertically(
                        shrinkTowards = Alignment.Top,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) + fadeOut(tween(130))
                ) {
                    ContextualSelectionBar(
                        selectedCount = selectedMediaCount,
                        totalDisplayedCount = totalDisplayedCount,
                        isRangeSelectionEnabled = isRangeSelectionEnabled,
                        rangeStartMediaId = rangeStartMediaId,
                        onToggleRangeSelection = {
                            onEvent(GalleryEvent.ToggleRangeSelection)
                        },
                        onSelectAllClick = {
                            onEvent(GalleryEvent.SelectAll)
                        },
                        onClearSelectionClick = {
                            onEvent(GalleryEvent.ClearSelection)
                        }
                    )
                }
            }
        }
    }
}