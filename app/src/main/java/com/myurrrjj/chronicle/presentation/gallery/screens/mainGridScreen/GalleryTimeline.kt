package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.usecase.MediaGroups
import com.myurrrjj.chronicle.presentation.gallery.components.UniversalMediaGrid
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import kotlinx.collections.immutable.ImmutableSet

@Composable
fun SharedTransitionScope.GalleryTimeline(
    groupedMedia: MediaGroups,
    currentViewMode: GalleryViewMode,
    gridState: LazyGridState,
    selectionMode: Boolean,
    selectedMediaIds: ImmutableSet<Long>,
    rangeStartMediaId: Long?,
    activeSharedMediaId: Long?,
    openedAlbumCoverId: Long?,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp,
    contentStartPadding: Dp,
    onEvent: (GalleryEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    UniversalMediaGrid(
        groupedMedia = groupedMedia,
        currentViewMode = currentViewMode,
        gridState = gridState,
        selectionMode = selectionMode,
        selectedMediaIds = selectedMediaIds,
        rangeStartMediaId = rangeStartMediaId,
        activeSharedMediaId = activeSharedMediaId,
        openedAlbumCoverId = openedAlbumCoverId,
        onMediaClick = {
            onEvent(GalleryEvent.MediaClicked(it))
        },
        onToggleSelection = {
            onEvent(GalleryEvent.ToggleMediaSelection(it))
        },
        onEnterSelectionMode = {
            onEvent(GalleryEvent.EnterSelectionMode)
        },
        onViewModeChanged = {
            onEvent(GalleryEvent.ChangeViewMode(it))
        },
        sharedTransitionScope = this,
        tabAnimatedVisibilityScope = animatedVisibilityScope,
        albumAnimatedVisibilityScope = galleryToDetailScope,
        contentBottomPadding = contentBottomPadding,
        contentStartPadding = contentStartPadding,
        modifier = modifier,
        onScrollStateChanged = {
            onEvent(GalleryEvent.GridScrollStateChanged(it))
        })
}