package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.domain.model.IndexingProgress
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
    gridState: LazyGridState,
    onRequestPermission: () -> Unit,
    onEvent: (GalleryEvent) -> Unit,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp = 0.dp,
    contentStartPadding: Dp = 0.dp,
    peopleIndexingState: State<IndexingProgress>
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = contentStartPadding,
                                bottom = contentBottomPadding
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        ContainedLoadingIndicator(
                            modifier = Modifier.size(64.dp),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            indicatorColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                !configState.hasPermission -> {
                    GalleryEmptyState(
                        icon = Icons.Rounded.Lock,
                        contentStartPadding = contentStartPadding,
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
                    GalleryEmptyState(
                        icon = Icons.Rounded.PhotoLibrary,
                        contentStartPadding = contentStartPadding,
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
                            Box(Modifier.padding(start = contentStartPadding)) {
                                GalleryOthersSelector(
                                    selected = interactionState.othersSelection,
                                    onSelectionChanged = {
                                        onEvent(
                                            GalleryEvent.OnOthersSelectionChanged(it)
                                        )
                                    }
                                )
                            }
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
                                    peopleIndexingState = peopleIndexingState,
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
                                GalleryEmptyState(
                                    icon = Icons.Rounded.Favorite,
                                    contentStartPadding = contentStartPadding,
                                    title = "No Favourites",
                                    description = "No items found.",
                                    buttonText = "Refresh",
                                    onClick = {
                                        onEvent(GalleryEvent.LoadMedia)
                                    },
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GalleryEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    buttonText: String,
    onClick: () -> Unit,
    contentStartPadding: Dp,
    contentBottomPadding: Dp
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = contentStartPadding),
        contentAlignment = Alignment.TopCenter
    ) {
        val compact = maxHeight - contentBottomPadding < 330.dp
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(
                    start = 24.dp,
                    end = 24.dp,
                    top = 16.dp,
                    bottom = contentBottomPadding + 16.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 60.dp else 88.dp)
                    .background(colors.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(if (compact) 28.dp else 40.dp),
                    tint = colors.onPrimaryContainer
                )
            }
            Spacer(Modifier.height(if (compact) 12.dp else 20.dp))
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
            Button(
                onClick = onClick,
                modifier = Modifier.heightIn(min = 52.dp),
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp)
            ) {
                Text(buttonText, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}