package com.myurrrjj.chronicle.presentation.gallery.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.util.ThumbnailSizes
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.MediaAsset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun UniversalMediaGrid(
    groupedMedia: ImmutableMap<String, ImmutableList<MediaAsset>>,
    currentViewMode: GalleryViewMode,
    gridState: LazyGridState,
    selectionMode: Boolean,
    selectedMediaIds: ImmutableSet<Long>,
    onMediaClick: (Long) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onEnterSelectionMode: () -> Unit,
    onViewModeChanged: (GalleryViewMode) -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    tabAnimatedVisibilityScope: AnimatedVisibilityScope,
    albumAnimatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
    contentTopPadding: Dp = 8.dp,
    contentBottomPadding: Dp = 0.dp,
    contentStartPadding: Dp = 0.dp,
    activeSharedMediaId: Long? = null,
    openedAlbumCoverId: Long? = null,
    rangeStartMediaId: Long? = null,
    onScrollStateChanged: (Boolean) -> Unit = {},
    matchedTimestamps: ImmutableMap<Long, Long> = persistentMapOf(),
    showGroupHeaders: Boolean = true
) {
    val spacing = 2.dp
    val sidePadding = 2.dp
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val availableWidthDp = screenWidthDp - (sidePadding * 2) - contentStartPadding

    val decodePx = remember(density, availableWidthDp, currentViewMode) {
        ThumbnailSizes.decodePxForGrid(
            density = density,
            availableWidthDp = availableWidthDp,
            minCellDp = currentViewMode.minCellSizeDp.dp,
            spacingDp = spacing
        ).coerceAtMost(
            if (currentViewMode.isMicroCell) 128
            else ThumbnailSizes.MAX_EDGE
        )
    }

    val isDense = currentViewMode.isDense
    val isMicroCell = currentViewMode.isMicroCell
    val upgradeIds = remember(gridState, currentViewMode) {
        mutableStateOf<Set<Long>>(emptySet())
    }

    val openMedia = remember(onMediaClick, upgradeIds) {
        { mediaId: Long ->
            upgradeIds.value = emptySet()
            onMediaClick(mediaId)
        }
    }

    LaunchedEffect(
        gridState, currentViewMode, tabAnimatedVisibilityScope, albumAnimatedVisibilityScope
    ) {
        if (!isDense) {
            return@LaunchedEffect
        }
        snapshotFlow {
            if (gridState.isScrollInProgress || sharedTransitionScope.isTransitionActive || tabAnimatedVisibilityScope.transition.currentState != EnterExitState.Visible || tabAnimatedVisibilityScope.transition.targetState != EnterExitState.Visible || albumAnimatedVisibilityScope.transition.currentState != EnterExitState.Visible || albumAnimatedVisibilityScope.transition.targetState != EnterExitState.Visible) {
                emptySet()
            } else {
                gridState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long }.toSet()
            }
        }.collectLatest { visibleIds ->
            upgradeIds.value = upgradeIds.value.intersect(visibleIds)
            if (visibleIds.isEmpty()) {
                return@collectLatest
            }
            delay(150L.milliseconds)
            upgradeIds.value = visibleIds
        }
    }

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { scrolling ->
                onScrollStateChanged(scrolling)
            }
    }

    var placementAnimationsEnabled by remember(currentViewMode) {
        mutableStateOf(false)
    }
    LaunchedEffect(currentViewMode) {
        delay(600L)
        placementAnimationsEnabled = true
    }


    val isGridScrolling = remember(gridState) {
        { gridState.isScrollInProgress }
    }

    val selectionNumbers = remember(groupedMedia, selectedMediaIds, selectionMode) {
        if (!selectionMode || selectedMediaIds.isEmpty()) {
            emptyMap()
        } else {
            buildMap<Long, Int> {
                var num = 1
                for (group in groupedMedia.values) {
                    for (media in group) {
                        if (media.id in selectedMediaIds) {
                            put(media.id, num++)
                        }
                    }
                }
            }
        }
    }


    val groupingReady = remember(groupedMedia, currentViewMode, showGroupHeaders) {
        if (!showGroupHeaders) return@remember groupedMedia.isNotEmpty()
        val expectedKeyLength = when (currentViewMode) {
            GalleryViewMode.DAY -> 10
            GalleryViewMode.MONTH -> 7
            GalleryViewMode.YEAR -> 4
        }

        groupedMedia.isNotEmpty() && groupedMedia.keys.all {
            it.length == expectedKeyLength
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = currentViewMode.minCellSizeDp.dp),
        contentPadding = PaddingValues(
            top = contentTopPadding,
            start = sidePadding + contentStartPadding,
            bottom = contentBottomPadding,
            end = sidePadding
        ),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing),
        modifier = modifier
            .fillMaxSize()
            .semantics {
                testTagsAsResourceId = true

                testTag = if (groupingReady && !gridState.isScrollInProgress) {
                    "gallery_grid_${currentViewMode.name}"
                } else {
                    "gallery_grid_${currentViewMode.name}_busy"
                }
            }
            .galleryZoomGesture(
                currentMode = currentViewMode, onViewModeChanged = onViewModeChanged
            )) {
        groupedMedia.forEach { (groupKey, mediaItems) ->
            if (mediaItems.isNotEmpty()) {
                if (showGroupHeaders) {
                    item(
                        key = "header_$groupKey",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "media_header"
                    ) {
                        val firstTimestamp = mediaItems.first().dateAdded
                        val headerText = remember(
                            groupKey, currentViewMode, firstTimestamp
                        ) {
                            currentViewMode.formatHeader(firstTimestamp)
                        }

                        MediaGroupHeader(
                            title = headerText,
                            mediaCount = mediaItems.size,
                            viewMode = currentViewMode,
                            modifier = timelineItemAnimation(
                                isMicroCell = isMicroCell,
                                placementAnimationsEnabled = placementAnimationsEnabled
                            )
                        )
                    }
                }
                items(

                    count = mediaItems.size,
                    contentType = { index -> if (mediaItems[index].isVideo) "video" else "photo" },
                    key = { index -> mediaItems[index].id }) { index ->
                    val mediaItem = mediaItems[index]
                    val isSelected = selectedMediaIds.contains(mediaItem.id)
                    val itemId = mediaItem.id
                    val upgradeAllowed by remember(itemId, upgradeIds) {
                        derivedStateOf {
                            itemId in upgradeIds.value
                        }

                    }
                    val isSharedTarget = itemId == activeSharedMediaId
                    val isAlbumCoverTarget = itemId == openedAlbumCoverId
                    val transitionActive =
                        !isDense && (isSharedTarget || isAlbumCoverTarget) && sharedTransitionScope.isTransitionActive
                    MediaItemCard(
                        isGridScrolling = if (isMicroCell) isGridScrolling else null,
                        isDense = isDense,
                        isMicroCell = isMicroCell,
                        decodePx = decodePx,
                        transitionActive = transitionActive,
                        media = mediaItem,
                        isSelected = isSelected,
                        selectionNumber = selectionNumbers[mediaItem.id],
                        isRangeStart = mediaItem.id == rangeStartMediaId,
                        selectionMode = selectionMode,
                        onEnterSelectionMode = onEnterSelectionMode,
                        sharedTransitionScope = sharedTransitionScope,
                        tabAnimatedVisibilityScope = tabAnimatedVisibilityScope,
                        albumAnimatedVisibilityScope = albumAnimatedVisibilityScope,
                        modifier = timelineItemAnimation(
                            isMicroCell = isMicroCell,
                            placementAnimationsEnabled = placementAnimationsEnabled
                        ),
                        isAlbumCoverTarget = isAlbumCoverTarget,
                        isSharedTarget = isSharedTarget,
                        onMediaClick = openMedia,
                        onToggleSelection = onToggleSelection,
                        upgradeAllowed = upgradeAllowed,
                        matchedTimestampMs = matchedTimestamps[mediaItem.id]
                    )
                }
            }
        }
    }
}

private fun LazyGridItemScope.timelineItemAnimation(
    isMicroCell: Boolean, placementAnimationsEnabled: Boolean
): Modifier {
    return when {
        isMicroCell -> Modifier
//        !placementAnimationsEnabled -> Modifier.animateItem(
//            placementSpec = null
//        )

        else -> Modifier.animateItem()
    }
}

@Composable
private fun MediaGroupHeader(
    title: String, mediaCount: Int, viewMode: GalleryViewMode, modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val titleStyle = when (viewMode) {
        GalleryViewMode.DAY -> typography.titleMedium
        GalleryViewMode.MONTH -> typography.titleLarge
        GalleryViewMode.YEAR -> typography.headlineMedium
    }

    val accentHeight = when (viewMode) {
        GalleryViewMode.DAY -> 22.dp
        GalleryViewMode.MONTH -> 28.dp
        GalleryViewMode.YEAR -> 34.dp
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = 6.dp, vertical = 10.dp
            )
            .background(
                color = colors.surfaceContainerHigh, shape = RoundedCornerShape(16.dp)
            )
            .padding(
                horizontal = 14.dp, vertical = 12.dp
            )
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(accentHeight)
                .background(
                    color = colors.primary, shape = CircleShape
                )
        )

        Text(
            text = title,
            style = titleStyle,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )

        Text(
            text = "$mediaCount items",
            style = typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onSecondaryContainer,
            modifier = Modifier
                .background(
                    color = colors.secondaryContainer, shape = CircleShape
                )
                .padding(
                    horizontal = 12.dp, vertical = 8.dp
                )
        )
    }
}

