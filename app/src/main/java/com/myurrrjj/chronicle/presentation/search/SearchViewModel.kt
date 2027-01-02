package com.myurrrjj.chronicle.presentation.search

import android.util.Log
import androidx.lifecycle.viewModelScope
import com.myurrrjj.chronicle.core.presentation.mvi.BaseViewModel
import com.myurrrjj.chronicle.core.search.PeopleQueryParser
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.domain.repository.FaceRepository
import com.myurrrjj.chronicle.domain.repository.PeopleSearchRequest
import com.myurrrjj.chronicle.domain.repository.SearchRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import com.myurrrjj.chronicle.domain.usecase.GroupMediaUseCase
import com.myurrrjj.chronicle.presentation.search.contract.SearchEffect
import com.myurrrjj.chronicle.presentation.search.contract.SearchEvent
import com.myurrrjj.chronicle.presentation.search.contract.SearchState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val faceRepository: FaceRepository,
    private val settingsRepository: SettingsRepository,
    private val groupMediaUseCase: GroupMediaUseCase,
    private val workOrchestrator: GalleryWorkOrchestrator,
    private val mlExecutionGate: MlExecutionGate
) : BaseViewModel<SearchEvent, SearchState, SearchEffect>() {

    private val searchQueryFlow = MutableStateFlow("")
    private val mediaFlow = MutableStateFlow<List<MediaAsset>>(emptyList())
    private val namedClustersFlow = MutableStateFlow<List<PersonCluster>>(emptyList())
    private val selectedClusterIdsFlow = MutableStateFlow<Set<Long>>(emptySet())
    private val exclusiveOnlyFlow = MutableStateFlow(false)
    private val disambiguationsFlow = MutableStateFlow<Map<String, Long>>(emptyMap())

    private data class SearchInput(
        val query: String,
        val selectedClusterIds: Set<Long>,
        val exclusiveOnly: Boolean,
        val disambiguations: Map<String, Long>,
        val clusters: List<PersonCluster>
    )

    private data class SearchMatch(
        val input: SearchInput,
        val ids: List<Long>,
        val timestamps: Map<Long, Long>,
        val chronological: Boolean
    )

    private data class ResolvedSearch(
        val input: SearchInput,
        val sourceMedia: List<MediaAsset>,
        val media: List<MediaAsset>,
        val timestamps: Map<Long, Long>,
        val chronological: Boolean
    )

    init {
        observeNamedPeople()
        observeFaceIndexingPending()
        observeSearchExecution()
        observeIndexingStatus()
        observeSemanticReadiness()
    }

    override fun createInitialState(): SearchState = SearchState()

    fun updateMedia(media: List<MediaAsset>) {
        mediaFlow.value = media
    }

    fun onGridScrollStateChanged(isScrolling: Boolean) {
        mlExecutionGate.setGridScrolling(isScrolling)
    }

    override fun handleEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.OnQueryChanged -> {
                setState {
                    copy(
                        query = event.query, searchError = null
                    )
                }
                searchQueryFlow.value = event.query
                clearSelection()
            }

            SearchEvent.ClearSearch -> {
                searchQueryFlow.value = ""
                selectedClusterIdsFlow.value = emptySet()
                exclusiveOnlyFlow.value = false
                disambiguationsFlow.value = emptyMap()
                setState {
                    copy(
                        query = "",
                        selectedClusterIds = persistentSetOf(),
                        exclusiveOnly = false,
                        rankedResults = persistentListOf(),
                        isRelevanceOrdered = false,
                        isExclusiveActive = false,
                        hasActivePeopleFilter = false,
                        ambiguousMatches = persistentListOf(),
                        disambiguations = persistentMapOf(),
                        groupedResults = persistentMapOf(),
                        matchedTimestamps = persistentMapOf(),
                        isSearching = false,
                        searchError = null
                    )
                }
                clearSelection()
            }

            is SearchEvent.TogglePersonChip -> {
                val updated = selectedClusterIdsFlow.value.toMutableSet().apply {
                    if (!add(event.clusterId)) remove(event.clusterId)
                }
                selectedClusterIdsFlow.value = updated
                if (updated.isEmpty() && searchQueryFlow.value.isBlank()) {
                    exclusiveOnlyFlow.value = false
                }
                setState {
                    copy(
                        selectedClusterIds = updated.toImmutableSet(),
                        exclusiveOnly = exclusiveOnlyFlow.value,
                        searchError = null
                    )
                }
                clearSelection()
            }

            SearchEvent.ToggleExclusiveOnly -> {
                val next = !exclusiveOnlyFlow.value
                exclusiveOnlyFlow.value = next
                setState {
                    copy(
                        exclusiveOnly = next, searchError = null
                    )
                }
                clearSelection()
            }

            is SearchEvent.SelectDisambiguation -> {
                val updated = disambiguationsFlow.value.toMutableMap().apply {
                    if (event.clusterId == null) {
                        remove(event.normalizedName)
                    } else {
                        put(event.normalizedName, event.clusterId)
                    }
                }
                disambiguationsFlow.value = updated
                setState {
                    copy(
                        disambiguations = updated.toImmutableMap(), searchError = null
                    )
                }
                clearSelection()
            }

            is SearchEvent.OnMediaClicked -> {
                if (uiState.value.selectionMode) {
                    toggleMediaSelection(event.mediaId)
                } else {
                    setEffect {
                        SearchEffect.NavigateToDetail(
                            event.mediaId, uiState.value.matchedTimestamps[event.mediaId]
                        )
                    }
                }
            }

            SearchEvent.OnBackClicked -> {
                setEffect { SearchEffect.NavigateBack }
            }

            is SearchEvent.ChangeViewMode -> {
                setState {
                    copy(currentViewMode = event.viewMode)
                }
            }

            SearchEvent.EnterSelectionMode -> {
                setState {
                    if (selectionMode) {
                        this
                    } else {
                        copy(
                            selectionMode = true,
                            selectedMediaIds = persistentSetOf(),
                            isRangeSelectionEnabled = false,
                            rangeStartMediaId = null
                        )
                    }
                }
            }

            SearchEvent.ExitSelectionMode -> clearSelection()

            SearchEvent.ToggleRangeSelection -> {
                setState {
                    if (!selectionMode) {
                        this
                    } else {
                        copy(
                            isRangeSelectionEnabled = !isRangeSelectionEnabled,
                            rangeStartMediaId = null
                        )
                    }
                }
            }

            SearchEvent.SelectAll -> {
                val allIds = displayedResultIds()
                setState {
                    if (!selectionMode) {
                        this
                    } else {
                        copy(selectedMediaIds = allIds.toImmutableSet(), rangeStartMediaId = null)
                    }
                }
            }

            SearchEvent.ClearSelection -> {
                setState {
                    if (!selectionMode) {
                        this
                    } else {
                        copy(selectedMediaIds = persistentSetOf(), rangeStartMediaId = null)
                    }
                }
            }

            is SearchEvent.ToggleMediaSelection -> toggleMediaSelection(event.mediaId)

            SearchEvent.RetryIndexing -> {
                retryIndexing()
            }
        }
    }

    private fun displayedResultIds(): List<Long> {
        val state = uiState.value
        return if (state.isRelevanceOrdered) {
            state.rankedResults.map { it.id }
        } else {
            state.groupedResults.values.flatten().map { it.id }
        }
    }

    private fun clearSelection() {
        setState {
            if (!selectionMode) {
                this
            } else {
                copy(
                    selectionMode = false,
                    selectedMediaIds = persistentSetOf(),
                    isRangeSelectionEnabled = false,
                    rangeStartMediaId = null
                )
            }
        }
    }

    private fun toggleMediaSelection(mediaId: Long) {
        setState {
            if (!selectionMode) return@setState this
            val selectedIds = selectedMediaIds.toPersistentSet()
            val rangeStart = rangeStartMediaId
            when {
                mediaId in selectedIds -> copy(
                    selectedMediaIds = selectedIds.remove(mediaId),
                    rangeStartMediaId = if (rangeStart == mediaId) null else rangeStart
                )

                !isRangeSelectionEnabled -> copy(selectedMediaIds = selectedIds.add(mediaId))

                rangeStart == null -> copy(
                    selectedMediaIds = selectedIds.add(mediaId),
                    rangeStartMediaId = mediaId
                )

                else -> {
                    val orderedIds = displayedResultIds()
                    val startIndex = orderedIds.indexOf(rangeStart)
                    val endIndex = orderedIds.indexOf(mediaId)
                    when {
                        endIndex == -1 -> this
                        startIndex == -1 -> copy(
                            selectedMediaIds = selectedIds.add(mediaId),
                            rangeStartMediaId = mediaId
                        )

                        else -> {
                            val range = orderedIds.subList(
                                minOf(startIndex, endIndex), maxOf(startIndex, endIndex) + 1
                            )
                            copy(
                                selectedMediaIds = selectedIds.addAll(range),
                                rangeStartMediaId = null
                            )
                        }
                    }
                }
            }
        }
    }

    private fun observeNamedPeople() {
        viewModelScope.launch {
            faceRepository.getAllClusters().collect { allClusters ->
                val named = allClusters.filter { it.name.isNotBlank() && it.mediaCount > 0 }
                    .sortedByDescending { it.mediaCount }
                namedClustersFlow.value = named

                val validIds = named.mapTo(hashSetOf()) { it.id }
                val prunedSelected =
                    selectedClusterIdsFlow.value.filterTo(linkedSetOf()) { it in validIds }
                if (prunedSelected != selectedClusterIdsFlow.value) {
                    selectedClusterIdsFlow.value = prunedSelected
                }
                val prunedDisambiguations =
                    disambiguationsFlow.value.filterValues { it in validIds }
                if (prunedDisambiguations != disambiguationsFlow.value) {
                    disambiguationsFlow.value = prunedDisambiguations
                    setState { copy(disambiguations = prunedDisambiguations.toImmutableMap()) }
                }

                setState {
                    copy(
                        namedPeople = named.toImmutableList(),
                        selectedClusterIds = prunedSelected.toImmutableSet()
                    )
                }
            }
        }
    }

    private fun observeFaceIndexingPending() {
        viewModelScope.launch {
            workOrchestrator.indexing.map {
                it[IndexingPipeline.PEOPLE] ?: IndexingProgress(pipeline = IndexingPipeline.PEOPLE)
            }.collect { progress ->
                val pending = (progress.total - progress.processed).coerceAtLeast(0)
                setState {
                    copy(unindexedPhotoCount = pending)
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSearchExecution() {
        viewModelScope.launch {

            val searchInputFlow = combine(
                searchQueryFlow,
                selectedClusterIdsFlow,
                exclusiveOnlyFlow,
                disambiguationsFlow,
                namedClustersFlow
            ) { query, selectedIds, exclusiveOnly, disambiguations, clusters ->
                SearchInput(
                    query = query,
                    selectedClusterIds = selectedIds,
                    exclusiveOnly = exclusiveOnly,
                    disambiguations = disambiguations,
                    clusters = clusters
                )
            }

            var lastDelayedQuery: String? = null

            val matchedIds: Flow<SearchMatch?> = combine(
                searchInputFlow, searchRepository.observeIndexChanges()
            ) { input, _ ->
                input
            }.transformLatest { input ->

                emit(null)
                val hasNoInput = input.query.isBlank() && input.selectedClusterIds.isEmpty()
                if (hasNoInput) {
                    lastDelayedQuery = null
                    setState {
                        copy(
                            groupedResults = persistentMapOf(),
                            rankedResults = persistentListOf(),
                            isRelevanceOrdered = false,
                            matchedTimestamps = persistentMapOf(),
                            ambiguousMatches = persistentListOf(),
                            hasActivePeopleFilter = false,
                            isExclusiveActive = false,
                            isSearching = false,
                            searchError = null
                        )
                    }
                    return@transformLatest
                }

                setState { copy(isSearching = true, searchError = null) }
                val queryChanged = input.query != lastDelayedQuery
                lastDelayedQuery = input.query
                if (queryChanged && input.query.isNotBlank()) {
                    delay(250L.milliseconds)
                }

                val parsed = PeopleQueryParser.parse(
                    rawQuery = input.query,
                    clusters = input.clusters,
                    disambiguations = input.disambiguations
                )

                val mergedRequiredGroups = buildList {
                    for (chipId in input.selectedClusterIds) {
                        add(setOf(chipId))
                    }
                    for (group in parsed.requiredGroups) {
                        val alreadyCovered =
                            group.size == 1 && group.first() in input.selectedClusterIds
                        if (!alreadyCovered) {
                            add(group)
                        }
                    }
                }

                val effectiveExclusive =
                    (parsed.exclusive || input.exclusiveOnly) && mergedRequiredGroups.isNotEmpty()

                val isSoftCommon =
                    parsed.isSoftCommonWordMatch && input.selectedClusterIds.isEmpty() && !input.exclusiveOnly

                val request = PeopleSearchRequest(
                    rawQuery = input.query,
                    residualText = parsed.residualText,
                    requiredGroups = mergedRequiredGroups,
                    excludedClusterIds = parsed.excludedClusterIds,
                    exclusive = effectiveExclusive,
                    isSoftCommonWordMatch = isSoftCommon
                )

                setState {
                    copy(
                        isSearching = true,
                        searchError = null,
                        hasActivePeopleFilter = request.hasPeopleFilter,
                        isExclusiveActive = effectiveExclusive,
                        ambiguousMatches = parsed.ambiguousMatches.toImmutableList()
                    )
                }

                try {
                    val items = searchRepository.searchMedia(request)
                    val ids = items.map { it.mediaId }
                    val timestamps = items.mapNotNull { item ->
                        item.matchedTimestampMs?.let { item.mediaId to it }
                    }.toMap()

                    emit(
                        SearchMatch(
                            input = input,
                            ids = ids,
                            timestamps = timestamps,
                            chronological = request.rawQuery.isBlank() && request.hasPeopleFilter
                        )
                    )

                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("SearchViewModel", "Search failed", e)

                    setState {
                        copy(
                            groupedResults = persistentMapOf(),
                            matchedTimestamps = persistentMapOf(),
                            isSearching = false,
                            searchError = "Couldn't complete the search."
                        )
                    }
                }
            }

            val resolvedMedia = matchedIds.combine(
                mediaFlow
            ) { match, media ->
                match to media
            }.mapLatest { (match, media) ->
                if (match == null) {
                    null
                } else {
                    withContext(Dispatchers.Default) {
                        val byId = media.associateBy { it.id }
                        ResolvedSearch(
                            input = match.input,
                            sourceMedia = media,
                            media = match.ids.mapNotNull { byId[it] },
                            timestamps = match.timestamps,
                            chronological = match.chronological
                        )
                    }
                }
            }

            resolvedMedia.combine(uiState.map { it.currentViewMode }
                .distinctUntilChanged()) { result, viewMode ->
                result to viewMode
            }.collectLatest { (result, viewMode) ->
                if (result == null) return@collectLatest
                try {
                    val ranked = withContext(Dispatchers.Default) {
                        if (result.chronological) result.media.sortedByDescending { it.dateAdded }
                        else result.media
                    }

                    if (result.input.query != searchQueryFlow.value || result.input.selectedClusterIds != selectedClusterIdsFlow.value || result.input.exclusiveOnly != exclusiveOnlyFlow.value || result.sourceMedia !== mediaFlow.value || viewMode != uiState.value.currentViewMode) {
                        return@collectLatest
                    }
                    if (result.chronological) {
                        val grouped = withContext(Dispatchers.Default) {
                            groupMediaUseCase(ranked, viewMode)
                        }
                        setState {
                            val validIds = ranked.mapTo(HashSet(ranked.size)) { it.id }
                            copy(
                                groupedResults = grouped,
                                rankedResults = persistentListOf(),
                                isRelevanceOrdered = false,
                                isSearching = false,
                                matchedTimestamps = result.timestamps.toImmutableMap(),
                                selectedMediaIds = selectedMediaIds.filter { it in validIds }
                                    .toImmutableSet(),
                                selectionMode = selectionMode && selectedMediaIds.any { it in validIds },
                                rangeStartMediaId = rangeStartMediaId?.takeIf { it in validIds }
                            )
                        }

                    } else {
                        setState {
                            val validIds = ranked.mapTo(HashSet(ranked.size)) { it.id }
                            copy(
                                groupedResults = persistentMapOf(),
                                rankedResults = ranked.toImmutableList(),
                                isRelevanceOrdered = true,
                                isSearching = false,
                                matchedTimestamps = result.timestamps.toImmutableMap(),
                                selectedMediaIds = selectedMediaIds.filter { it in validIds }
                                    .toImmutableSet(),
                                selectionMode = selectionMode && selectedMediaIds.any { it in validIds },
                                rangeStartMediaId = rangeStartMediaId?.takeIf { it in validIds }
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("SearchViewModel", "Grouping failed", e)
                    setState {
                        copy(
                            groupedResults = persistentMapOf(),
                            rankedResults = persistentListOf(),
                            matchedTimestamps = persistentMapOf(),
                            isSearching = false,
                            searchError = "Couldn't display search results."
                        )
                    }

                }
            }
        }
    }

    private fun observeSemanticReadiness() {
        viewModelScope.launch {
            combine(
                settingsRepository.settings.map { it.semanticSearchEnabled }
                    .distinctUntilChanged(),
                workOrchestrator.modelDownloadProgress.map {
                    it.status == ModelDownloadStatus.DOWNLOADED
                }.distinctUntilChanged(),
                workOrchestrator.indexing.map {
                    it[IndexingPipeline.SMART_SEARCH]
                        ?: IndexingProgress(pipeline = IndexingPipeline.SMART_SEARCH)
                }) { enabled, downloaded, progress ->
                (enabled && downloaded) to progress
            }.collect { (active, progress) ->
                setState {
                    copy(
                        isSemanticActive = active, semanticIndexing = progress
                    )
                }
            }
        }
    }

    private fun observeIndexingStatus() {
        viewModelScope.launch {
            try {
                workOrchestrator.searchStatus.collect { status ->
                    setState {
                        copy(
                            isIndexing = status.isRunning, indexingError = status.error
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchViewModel", "Index observation failed", e)

                setState {
                    copy(
                        isIndexing = false, indexingError = "Couldn't observe search indexing."
                    )
                }
            }
        }
    }

    private fun retryIndexing() {
        viewModelScope.launch {
            try {
                workOrchestrator.enqueueFastMetadataSync(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchViewModel", "Couldn't schedule indexing", e)

                setState {
                    copy(
                        indexingError = "Couldn't schedule search indexing."
                    )
                }
            }
        }
    }
}