package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.core.presentation.indexing.FaceIndexingProgressCard
import com.myurrrjj.chronicle.presentation.gallery.components.AlbumCard
import com.myurrrjj.chronicle.presentation.gallery.components.EmptyStateView
import com.myurrrjj.chronicle.presentation.gallery.components.PersonClusterCard
import com.myurrrjj.chronicle.presentation.gallery.components.UniversalMediaGrid
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryState
import com.myurrrjj.chronicle.presentation.gallery.model.GalleryTab
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SharedTransitionScope.GalleryGridContent(
    state: GalleryState,
    gridState: LazyGridState,
    onRequestPermission: () -> Unit,
    onEvent: (GalleryEvent) -> Unit,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp = 0.dp,
    contentStartPadding: Dp = 0.dp,
//    contentTopPadding: Dp
) {
    val contentState = (state).contentState
    val configState = (state).configState
    val interactionState = (state).interactionState
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = interactionState.selectedTab,

            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) {
                    (slideInHorizontally { width -> width } + fadeIn()) togetherWith
                            (slideOutHorizontally { width -> -width } + fadeOut())
                } else {
                    (slideInHorizontally { width -> -width } + fadeIn()) togetherWith
                            (slideOutHorizontally { width -> width } + fadeOut())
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

                (tab == GalleryTab.ALBUMS && contentState.albums.isEmpty()) || (tab != GalleryTab.ALBUMS && tab != GalleryTab.OTHERS && contentState.displayedMediaList.isEmpty()) -> {
                    EmptyStateView(
                        title = "No Content Found",
                        description = "Your gallery section is empty. Take some photos to get started!",
                        buttonText = "Refresh",
                        onClick = { onEvent(GalleryEvent.LoadMedia) },
                        contentBottomPadding = contentBottomPadding
                    )
                }

                else -> {
                    val isPeopleTab =
                        tab == GalleryTab.OTHERS && interactionState.othersSelection == OthersSelection.PEOPLE
                    val isFavouritesTab =
                        tab == GalleryTab.OTHERS && interactionState.othersSelection == OthersSelection.FAVOURITES

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (tab == GalleryTab.OTHERS) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
//                                    .padding(top = contentTopPadding),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    FlowRow(
                                        modifier = Modifier.padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        maxItemsInEachRow = 2
                                    ) {
                                        OthersSelection.entries.forEach { selection ->
                                            val isSelected =
                                                interactionState.othersSelection == selection
                                            val containerColor by animateColorAsState(
                                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                label = "SegmentContainerColor"
                                            )
                                            val contentColor by animateColorAsState(
                                                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                label = "SegmentContentColor"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(containerColor)
                                                    .bouncyClick {
                                                        onEvent(
                                                            GalleryEvent.OnOthersSelectionChanged(
                                                                selection
                                                            )
                                                        )
                                                    }
                                                    .heightIn(min = 48.dp)
                                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = selection.title,
                                                    color = contentColor,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val isOthersEmpty = tab == GalleryTab.OTHERS &&
                                ((isPeopleTab && contentState.peopleClusters.isEmpty()) ||
                                        (isFavouritesTab && contentState.displayedMediaList.isEmpty()))

                        if (isPeopleTab) {
                            FaceIndexingProgressCard(
                                progress = state.faceIndexing,
                                onPause = { onEvent(GalleryEvent.PauseFaceIndexing) },
                                onResume = { onEvent(GalleryEvent.ResumeFaceIndexing) },
                                onForceStop = { onEvent(GalleryEvent.ForceStopFaceIndexing) },
                                onReset = { onEvent(GalleryEvent.ResetFaceIndexing) },
                                modifier = Modifier
                                    .padding(start = contentStartPadding + 2.dp)
                                    .padding(horizontal = 16.dp, vertical = 4.dp)                            )
                        }

                        if (isOthersEmpty) {
                            EmptyStateView(
                                title = if (isPeopleTab) "Find People" else "No Favourites",
                                description = if (isPeopleTab) {
                                    "Chronicle can group your photos by the people in them. " +
                                            "It scans on this device, in the background, and you " +
                                            "can pause it whenever you need your phone."
                                } else {
                                    "No items found."
                                },
                                buttonText = if (isPeopleTab) {
                                    if (state.faceIndexing.canResume) "Resume Indexing" else "Start Indexing"
                                } else {
                                    "Refresh"
                                },
                                onClick = {
                                    if (isPeopleTab) {
                                        if (state.faceIndexing.canResume) {
                                            onEvent(GalleryEvent.ResumeFaceIndexing)
                                        } else {
                                            onEvent(GalleryEvent.OpenFaceIndexingSheet)
                                        }
                                    } else {
                                        onEvent(GalleryEvent.LoadMedia)
                                    }
                                },
                                modifier = Modifier.padding(top = 64.dp),
                                contentBottomPadding = contentBottomPadding
                            )
                        } else {
                            when {
                                tab == GalleryTab.ALBUMS -> {
                                    LazyVerticalGrid(
                                        state = gridState,
                                        columns = GridCells.Adaptive(minSize = 150.dp),
                                        contentPadding = PaddingValues(
                                            top = 8.dp,
                                            start = 2.dp + contentStartPadding,
                                            end = 2.dp,
                                            bottom = contentBottomPadding
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(
                                            count = contentState.albums.size,
                                            key = { index ->
                                                contentState.albums[index].name ?: "Unknown"
                                            }
                                        ) { index ->
                                            AlbumCard(
                                                album = contentState.albums[index],
                                                albumAnimatedVisibilityScope = galleryToDetailScope,
                                                tabAnimatedVisibilityScope = animatedVisibilityScope,
                                                onClick = {
                                                    onEvent(
                                                        GalleryEvent.OpenAlbum(
                                                            contentState.albums[index]
                                                        )
                                                    )
                                                },
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                }

                                isPeopleTab -> {
                                    LazyVerticalGrid(
                                        state = gridState,
                                        columns = GridCells.Adaptive(minSize = 140.dp),
                                        contentPadding = PaddingValues(
                                            top = 8.dp,
                                            start = 2.dp + contentStartPadding,
                                            end = 2.dp,
                                            bottom = contentBottomPadding
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(
                                            count = contentState.peopleClusters.size,
                                            key = { index -> contentState.peopleClusters[index].id }
                                        ) { index ->
                                            val cluster = contentState.peopleClusters[index]
                                            PersonClusterCard(
                                                cluster = cluster,
                                                coverMedia = null,
                                                onClick = { onEvent(GalleryEvent.OpenPerson(cluster)) },
                                                personAnimatedVisibilityScope = galleryToDetailScope,
                                                tabAnimatedVisibilityScope = animatedVisibilityScope,
                                                modifier = Modifier.animateItem()
                                            )
                                        }
                                    }
                                }

                                else -> {
                                    UniversalMediaGrid(
                                        groupedMedia = contentState.groupedMedia,
                                        currentViewMode = configState.currentViewMode,
                                        gridState = gridState,
                                        selectionMode = interactionState.selectionMode,
                                        selectedMediaIds = interactionState.selectedMediaIds,
                                        rangeStartMediaId = interactionState.rangeStartMediaId,
                                        onMediaClick = { onEvent(GalleryEvent.MediaClicked(it)) },
                                        onToggleSelection = {
                                            onEvent(
                                                GalleryEvent.ToggleMediaSelection(
                                                    it
                                                )
                                            )
                                        },
                                        onEnterSelectionMode = { onEvent(GalleryEvent.EnterSelectionMode) },
                                        onViewModeChanged = { onEvent(GalleryEvent.ChangeViewMode(it)) },
                                        sharedTransitionScope = this@GalleryGridContent,
                                        tabAnimatedVisibilityScope = animatedVisibilityScope,
                                        albumAnimatedVisibilityScope = galleryToDetailScope,
                                        modifier = Modifier.weight(1f),
                                        contentBottomPadding = contentBottomPadding,
                                        contentStartPadding = contentStartPadding,
                                        activeSharedMediaId = interactionState.activeSharedMediaId,
                                        openedAlbumCoverId = interactionState.openedAlbum?.coverMedia?.id)
//                                                contentTopPadding = if (tab == GalleryTab.OTHERS) 8.dp else contentTopPadding                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
