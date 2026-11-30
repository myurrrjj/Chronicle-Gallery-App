package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.presentation.gallery.components.EmptyStateView
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryUiConfig
import com.myurrrjj.chronicle.presentation.gallery.contract.InteractionState
import com.myurrrjj.chronicle.presentation.gallery.contract.MediaContentState
import com.myurrrjj.chronicle.presentation.gallery.model.GalleryTab
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharedTransitionScope.GalleryTabContent(
    contentState: MediaContentState,
    configState: GalleryUiConfig,
    interactionState: InteractionState,
    faceIndexingState: State<FaceIndexingProgress>,
    gridState: LazyGridState,
    onRequestPermission: () -> Unit,
    onEvent: (GalleryEvent) -> Unit,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp = 0.dp,
    contentStartPadding: Dp = 0.dp
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = interactionState.selectedTab,
            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) {
                    (slideInHorizontally { it } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it } + fadeOut())
                } else {
                    (slideInHorizontally { -it } + fadeIn()) togetherWith
                            (slideOutHorizontally { it } + fadeOut())
                }
            },
            label = "TabContent"
        ) { tab ->
            when {
                configState.isLoading -> {
                    LoadingIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                !configState.hasPermission -> {
                    EmptyStateView(
                        title = "Access Required",
                        description = "To display your beautiful memories, we need access to your device's photos and videos.",
                        buttonText = "Grant Permission",
                        onClick = onRequestPermission,
                        contentBottomPadding = contentBottomPadding
                    )
                }

                tab == GalleryTab.ALBUMS &&
                        contentState.albums.isEmpty() ||
                        tab != GalleryTab.ALBUMS &&
                        tab != GalleryTab.OTHERS &&
                        contentState.displayedMediaList.isEmpty() -> {
                    EmptyStateView(
                        title = "No Content Found",
                        description = "Your gallery section is empty. Take some photos to get started!",
                        buttonText = "Refresh",
                        onClick = {
                            onEvent(GalleryEvent.LoadMedia)
                        },
                        contentBottomPadding = contentBottomPadding
                    )
                }

                else -> {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (tab == GalleryTab.OTHERS) {
                            GalleryOthersSelector(
                                selected = interactionState.othersSelection,
                                onSelectionChanged = {
                                    onEvent(
                                        GalleryEvent.OnOthersSelectionChanged(it)
                                    )
                                }
                            )
                        }

                        when {
                            tab == GalleryTab.ALBUMS -> {
                                GalleryAlbumsGrid(
                                    albums = contentState.albums,
                                    gridState = gridState,
                                    galleryToDetailScope = galleryToDetailScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    contentBottomPadding = contentBottomPadding,
                                    contentStartPadding = contentStartPadding,
                                    onAlbumClick = {
                                        onEvent(GalleryEvent.OpenAlbum(it))
                                    }
                                )
                            }

                            tab == GalleryTab.OTHERS &&
                                    interactionState.othersSelection ==
                                    OthersSelection.PEOPLE -> {
                                GalleryPeopleContent(
                                    people = contentState.peopleClusters,
                                    faceIndexingState = faceIndexingState,
                                    gridState = gridState,
                                    galleryToDetailScope = galleryToDetailScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    contentBottomPadding = contentBottomPadding,
                                    contentStartPadding = contentStartPadding,
                                    onEvent = onEvent
                                )
                            }

                            tab == GalleryTab.OTHERS &&
                                    interactionState.othersSelection ==
                                    OthersSelection.FAVOURITES &&
                                    contentState.displayedMediaList.isEmpty() -> {
                                EmptyStateView(
                                    title = "No Favourites",
                                    description = "No items found.",
                                    buttonText = "Refresh",
                                    onClick = {
                                        onEvent(GalleryEvent.LoadMedia)
                                    },
                                    modifier = Modifier.padding(top = 64.dp),
                                    contentBottomPadding = contentBottomPadding
                                )
                            }

                            else -> {
                                GalleryTimeline(
                                    groupedMedia = contentState.groupedMedia,
                                    currentViewMode = configState.currentViewMode,
                                    gridState = gridState,
                                    selectionMode = interactionState.selectionMode,
                                    selectedMediaIds = interactionState.selectedMediaIds,
                                    rangeStartMediaId = interactionState.rangeStartMediaId,
                                    activeSharedMediaId = interactionState.activeSharedMediaId,
                                    openedAlbumCoverId = interactionState.openedAlbum?.coverMedia?.id,
                                    galleryToDetailScope = galleryToDetailScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    contentBottomPadding = contentBottomPadding,
                                    contentStartPadding = contentStartPadding,
                                    onEvent = onEvent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}