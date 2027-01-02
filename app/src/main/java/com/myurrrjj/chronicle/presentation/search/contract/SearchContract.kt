package com.myurrrjj.chronicle.presentation.search.contract

import com.myurrrjj.chronicle.core.presentation.mvi.ViewEvent
import com.myurrrjj.chronicle.core.presentation.mvi.ViewSideEffect
import com.myurrrjj.chronicle.core.presentation.mvi.ViewState
import com.myurrrjj.chronicle.core.search.AmbiguousPersonMatch
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.PersonCluster
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf

enum class SearchDisplayState { IDLE, SEARCHING, RESULTS, EMPTY, ERROR }

data class SearchState(
    val query: String = "",
    val isSearching: Boolean = false,
    val isIndexing: Boolean = false,
    val indexingProgress: Float = 0f,
    val currentViewMode: GalleryViewMode = GalleryViewMode.DAY,
    val searchError: String? = null,
    val indexingError: String? = null,
    val groupedResults: ImmutableMap<String, ImmutableList<MediaAsset>> = persistentMapOf(),
    val rankedResults: ImmutableList<MediaAsset> = persistentListOf(),
    val isRelevanceOrdered: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedMediaIds: ImmutableSet<Long> = persistentSetOf(),
    val isRangeSelectionEnabled: Boolean = false,
    val rangeStartMediaId: Long? = null,
    val namedPeople: ImmutableList<PersonCluster> = persistentListOf(),
    val selectedClusterIds: ImmutableSet<Long> = persistentSetOf(),
    val exclusiveOnly: Boolean = false,
    val isExclusiveActive: Boolean = false,
    val hasActivePeopleFilter: Boolean = false,
    val ambiguousMatches: ImmutableList<AmbiguousPersonMatch> = persistentListOf(),
    val disambiguations: ImmutableMap<String, Long> = persistentMapOf(),
    val unindexedPhotoCount: Int = 0,
    val matchedTimestamps: ImmutableMap<Long, Long> = persistentMapOf(),
    val isSemanticActive: Boolean = false,
    val semanticIndexing: IndexingProgress = IndexingProgress(pipeline = IndexingPipeline.SMART_SEARCH)
) : ViewState {
    val displayState: SearchDisplayState
        get() = when {
            searchError != null -> SearchDisplayState.ERROR
            query.isBlank() && !hasActivePeopleFilter -> SearchDisplayState.IDLE
            isSearching -> SearchDisplayState.SEARCHING
            rankedResults.isNotEmpty() || groupedResults.isNotEmpty() -> SearchDisplayState.RESULTS
            else -> SearchDisplayState.EMPTY
        }
}


sealed class SearchEvent : ViewEvent {
    data class OnQueryChanged(val query: String) : SearchEvent()
    object ClearSearch : SearchEvent()
    data class OnMediaClicked(val mediaId: Long) : SearchEvent()
    object OnBackClicked : SearchEvent()
    data class ChangeViewMode(val viewMode: GalleryViewMode) : SearchEvent()
    object EnterSelectionMode : SearchEvent()
    object ExitSelectionMode : SearchEvent()
    data class ToggleMediaSelection(val mediaId: Long) : SearchEvent()
    object SelectAll : SearchEvent()
    object ClearSelection : SearchEvent()
    object ToggleRangeSelection : SearchEvent()
    object RetryIndexing : SearchEvent()
    data class TogglePersonChip(val clusterId: Long) : SearchEvent()
    object ToggleExclusiveOnly : SearchEvent()
    data class SelectDisambiguation(val normalizedName: String, val clusterId: Long?) :
        SearchEvent()
}

sealed class SearchEffect : ViewSideEffect {
    data class NavigateToDetail(
        val mediaId: Long, val initialSeekMs: Long? = null
    ) : SearchEffect()

    object NavigateBack : SearchEffect()
}