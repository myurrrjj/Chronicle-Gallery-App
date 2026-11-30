package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myurrrjj.chronicle.core.util.rememberScrollingUp
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.presentation.gallery.GalleryViewModel
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.gallery.model.Album
import com.myurrrjj.chronicle.presentation.gallery.model.GalleryTab
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection
import com.myurrrjj.chronicle.presentation.navigation.rememberWindowLayout
import kotlinx.coroutines.launch

data class GalleryCollectionTarget(
    val album: Album?, val person: PersonCluster?
)


@Suppress("EffectKeys")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedContentScope,
    viewModel: GalleryViewModel,
    onRequestPermission: () -> Unit
) {
    val gridCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = .1f, behindFraction = 0f)

    }
    val gridState = rememberLazyGridState(cacheWindow = gridCacheWindow)
    val isScrollingUp = rememberScrollingUp(gridState)
    val coroutineScope = rememberCoroutineScope()
    val galleryState = viewModel.uiState.collectAsStateWithLifecycle()
    val contentState by remember(galleryState) {
        derivedStateOf(policy = structuralEqualityPolicy()) {
            galleryState.value.contentState
        }
    }
    val configState by remember(galleryState) {
        derivedStateOf(structuralEqualityPolicy()) {
            galleryState.value.configState
        }
    }
    val interactionState by remember(galleryState) {
        derivedStateOf(structuralEqualityPolicy()) {
            galleryState.value.interactionState
        }
    }

    val faceIndexingState = remember(galleryState) {
        derivedStateOf(structuralEqualityPolicy()) {
            galleryState.value.faceIndexing
        }
    }


    val totalSelectableCount = remember(contentState.groupedMedia) {
        contentState.groupedMedia.values.sumOf { it.size }
    }

//    val canSelectMedia =
//        configState.hasPermission &&
//                !configState.isLoading &&
//                isViewingMedia &&
//                totalSelectableCount > 0


    val layout = rememberWindowLayout()

    var bottomBarSize by remember { mutableStateOf(IntSize.Zero) }
    var selectionControlsHeightPx by remember {
        mutableIntStateOf(0)
    }
    val density = LocalDensity.current
    val bottomBarHeight = with(density) { bottomBarSize.height.toDp() }
    val bottomBarWidth = with(density) { bottomBarSize.width.toDp() }
    val navigationBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val contentBottomPadding = if (layout.useNavigationRail) {
        navigationBarInset + 16.dp
    } else {
        bottomBarHeight + navigationBarInset + 16.dp
    }
    val contentStartPadding = if (layout.useNavigationRail) {
        bottomBarWidth + 8.dp
    } else {
        0.dp
    }

    BackHandler(
        enabled = interactionState.selectionMode || interactionState.openedAlbum != null || interactionState.openedPersonCluster != null
    ) {
        if (interactionState.selectionMode) {
            viewModel.setEvent(GalleryEvent.ExitSelectionMode)
        } else if (interactionState.openedAlbum != null) {
            viewModel.setEvent(GalleryEvent.CloseAlbum)
        } else if (interactionState.openedPersonCluster != null) {
            viewModel.setEvent(GalleryEvent.ClosePerson)
        }
    }
    val topBarState = rememberTopAppBarState()

    val keepTopBarPinned =
        interactionState.selectionMode ||
                selectionControlsHeightPx > 0

    val currentPinState by rememberUpdatedState(
        keepTopBarPinned
    )

    val normalScrollBehaviour =
        TopAppBarDefaults.enterAlwaysScrollBehavior(
            state = topBarState,
            canScroll = { !currentPinState }
        )

    val selectionScrollBehaviour =
        TopAppBarDefaults.pinnedScrollBehavior(
            state = topBarState
        )

    val scrollBehaviour = if (keepTopBarPinned) {
        selectionScrollBehaviour
    } else {
        normalScrollBehaviour
    }

    LaunchedEffect(keepTopBarPinned) {
        if (keepTopBarPinned) {
            animate(
                initialValue = topBarState.heightOffset,
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) { value, _ ->
                topBarState.heightOffset = value
            }
        }
    }
    val mediaCount = when {
        interactionState.openedAlbum != null ||
                interactionState.openedPersonCluster != null ->
            totalSelectableCount

        interactionState.selectedTab == GalleryTab.ALBUMS ->
            contentState.albums.size

        interactionState.selectedTab == GalleryTab.OTHERS &&
                interactionState.othersSelection == OthersSelection.PEOPLE ->
            contentState.peopleClusters.size

        else -> totalSelectableCount
    }


    val onEvent = remember(viewModel) { viewModel::setEvent }

    val benchmarkContext = LocalContext.current.applicationContext

    if (benchmarkContext.packageName.endsWith(".testRelease")) {
        DisposableEffect(benchmarkContext, viewModel) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val mode = GalleryViewMode.entries.firstOrNull {
                        it.name == intent.getStringExtra("gallery_view_mode")
                    } ?: return

                    viewModel.setEvent(
                        GalleryEvent.ChangeViewMode(mode)
                    )
                }
            }

            ContextCompat.registerReceiver(
                benchmarkContext,
                receiver,
                IntentFilter(
                    "com.myurrrjj.chronicle.benchmark.CHANGE_VIEW_MODE"
                ),
                ContextCompat.RECEIVER_EXPORTED
            )

            onDispose {
                benchmarkContext.unregisterReceiver(receiver)
            }
        }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .nestedScroll(scrollBehaviour.nestedScrollConnection)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            GalleryTopAppBar(
                selectionMode = interactionState.selectionMode,
                selectedMediaCount =
                    interactionState.selectedMediaIds.size,
                totalDisplayedCount = totalSelectableCount,
                mediaCount = mediaCount,
                isRangeSelectionEnabled =
                    interactionState.isRangeSelectionEnabled,
                rangeStartMediaId =
                    interactionState.rangeStartMediaId,
                scrollBehaviour = scrollBehaviour,
                onSelectionControlsHeightChanged = { height ->
                    selectionControlsHeightPx = height
                },
                onEvent = onEvent
            )



            AnimatedContent(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),

                targetState = GalleryCollectionTarget(
                    interactionState.openedAlbum, interactionState.openedPersonCluster
                ),
                contentKey = { target ->
                    val person = target.person
                    val album = target.album
                    when {
                        person != null -> "person_${person.id}"
                        album != null -> "album_${album.name ?: "Unknown"}"
                        else -> "gallery"
                    }
                },
                transitionSpec = {
                    val isOpeningDetail =
                        targetState.album != null || targetState.person != null

                    if (isOpeningDetail) {
                        (slideInHorizontally { width -> width } + fadeIn()) togetherWith (slideOutHorizontally { width -> -width } + fadeOut())
                    } else {
                        (slideInHorizontally { width -> -width } + fadeIn()) togetherWith (slideOutHorizontally { width -> width } + fadeOut())
                    }
                }, label = "GalleryToDetail"
            ) { target ->
                val galleryToDetailScope = this@AnimatedContent

                if (target.album != null || target.person != null) {
                    with(sharedTransitionScope) {
                        GalleryCollectionContent(
                            target = target,
                            selectionMode = interactionState.selectionMode,
                            groupedMedia = contentState.groupedMedia,
                            currentViewMode = configState.currentViewMode,
                            selectedMediaIds = interactionState.selectedMediaIds,
                            rangeStartMediaId = interactionState.rangeStartMediaId,
                            activeSharedMediaId = interactionState.activeSharedMediaId,
                            onEvent = onEvent,
                            galleryToDetailScope = galleryToDetailScope,
                            tabAnimatedVisibilityScope = animatedVisibilityScope,
//                                contentTopPadding = contentTopPadding,
                            contentBottomPadding = contentBottomPadding
                        )
                    }
                } else {
                    with(sharedTransitionScope) {
                        GalleryTabContent(
                            contentState = contentState,
                            configState = configState,
                            interactionState = interactionState,
                            faceIndexingState = faceIndexingState,
                            gridState = gridState,
                            onRequestPermission = onRequestPermission,
                            onEvent = onEvent,
                            galleryToDetailScope = galleryToDetailScope,
                            animatedVisibilityScope = animatedVisibilityScope,
//                                contentTopPadding = contentTopPadding,
                            contentBottomPadding = contentBottomPadding,
                            contentStartPadding = contentStartPadding
                        )
                    }
                }
            }
        }


        val isMainGallery =
            interactionState.openedAlbum == null && interactionState.openedPersonCluster == null
        val hasContent = if (interactionState.selectedTab == GalleryTab.ALBUMS) {
            contentState.albums.isNotEmpty()
        } else if (interactionState.selectedTab == GalleryTab.OTHERS && interactionState.othersSelection == OthersSelection.PEOPLE) {
            contentState.peopleClusters.isNotEmpty()
        } else {
            contentState.displayedMediaList.isNotEmpty()
        }

        with(sharedTransitionScope) {
            GalleryBottomBar(
                selectionMode = interactionState.selectionMode,
                isMainGallery = isMainGallery,
                hasContent = hasContent,
                isScrollingUp = isScrollingUp,
                selectedMediaIds = interactionState.selectedMediaIds,
                masterMediaList = contentState.masterMediaList,
                selectedTab = interactionState.selectedTab,
                layout = layout,
                animatedVisibilityScope = animatedVisibilityScope,
                onActionClick = { action, selectedMedia ->
                    onEvent(GalleryEvent.PerformMediaAction(action, selectedMedia))
                },
                onTabClick = {
                    coroutineScope.launch {
                        gridState.animateScrollToItem(0)
                    }
                },
                onTabSelected = { tab ->
                    onEvent(GalleryEvent.OnTabSelected(tab))
                },
                onBarSizeChanged = { bottomBarSize = it })
        }
    }



    GalleryFaceIndexingSheet(
        galleryState = galleryState,
        onEvent = onEvent
    )
}
