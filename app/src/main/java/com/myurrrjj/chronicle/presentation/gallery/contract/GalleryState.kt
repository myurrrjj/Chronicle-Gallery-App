package com.myurrrjj.chronicle.presentation.gallery.contract

import com.myurrrjj.chronicle.core.presentation.mvi.ViewState
import com.myurrrjj.chronicle.domain.model.FaceIndexingOptions
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.MediaDetailsBundle
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.domain.usecase.MediaGroups
import com.myurrrjj.chronicle.domain.usecase.MediaGroupsByMode
import com.myurrrjj.chronicle.presentation.gallery.InfoSheetState
import com.myurrrjj.chronicle.presentation.gallery.model.Album
import com.myurrrjj.chronicle.presentation.gallery.model.GalleryTab
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf

data class GalleryUiConfig(
    val isLoading: Boolean = true,
    val error: String? = null,
    val hasPermission: Boolean = false,
    val currentViewMode: GalleryViewMode = GalleryViewMode.DAY,
    val autoPlayVideo: Boolean = true,
    val videoSeekSeconds: Int = 5
)

data class MediaContentState(
    val masterMediaList: ImmutableList<MediaAsset> = persistentListOf(),
    val displayedMediaList: ImmutableList<MediaAsset> = persistentListOf(),
    val favouriteMediaList: ImmutableList<MediaAsset> = persistentListOf(),
    val favoriteMediaIds: ImmutableSet<Long> = persistentSetOf(),
    val groupedMedia: ImmutableMap<String, ImmutableList<MediaAsset>> = persistentMapOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val peopleClusters: ImmutableList<PersonCluster> = persistentListOf(),
    val groupedMediaByMode: MediaGroupsByMode = persistentMapOf()
) {

    fun groupsFor(mode: GalleryViewMode): MediaGroups {
        return groupedMediaByMode[mode] ?: persistentMapOf()
    }

    fun withTimeline(
        mediaList: ImmutableList<MediaAsset>,
        groupings: MediaGroupsByMode,
        viewMode: GalleryViewMode
    ): MediaContentState {
        return copy(
            displayedMediaList = mediaList,
            groupedMediaByMode = groupings,
            groupedMedia = groupings[viewMode] ?: persistentMapOf()
        )
    }
}

data class InteractionState(
    val selectedTab: GalleryTab = GalleryTab.ALL,
    val othersSelection: OthersSelection = OthersSelection.FAVOURITES,
    val openedAlbum: Album? = null,
    val openedPersonCluster: PersonCluster? = null,
    val selectionMode: Boolean = false,
    val isRangeSelectionEnabled: Boolean = false,
    val rangeStartMediaId: Long? = null,
    val selectedMediaIds: ImmutableSet<Long> = persistentSetOf(),
    val activeSharedMediaId: Long? = null,
    val detailScopeIds: ImmutableList<Long>? = null
) {
    fun withoutSelection() = copy(
        selectionMode = false,
        isRangeSelectionEnabled = false,
        rangeStartMediaId = null,
        selectedMediaIds = persistentSetOf()
    )
}

data class GalleryState(
    val configState: GalleryUiConfig = GalleryUiConfig(),
    val contentState: MediaContentState = MediaContentState(),
    val interactionState: InteractionState = InteractionState(),
    val infoSheetState: InfoSheetState = InfoSheetState.Closed,
    val prefetchedMediaId: Long? = null,
    val prefetchedBundle: MediaDetailsBundle? = null,
    val faceIndexing: FaceIndexingProgress = FaceIndexingProgress(),
    val faceIndexingOptions: FaceIndexingOptions = FaceIndexingOptions(),
    val showFaceIndexingSheet: Boolean = false
) : ViewState
