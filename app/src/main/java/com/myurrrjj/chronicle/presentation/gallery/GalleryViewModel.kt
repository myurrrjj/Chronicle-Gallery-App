package com.myurrrjj.chronicle.presentation.gallery

import android.os.Build
import android.util.Log
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import coil.ImageLoader
import com.myurrrjj.chronicle.core.indexing.FaceIndexingController
import com.myurrrjj.chronicle.core.indexing.LocationIndexingController
import com.myurrrjj.chronicle.core.indexing.SearchIndexingController
import com.myurrrjj.chronicle.core.presentation.mvi.BaseViewModel
import com.myurrrjj.chronicle.core.util.RawThumbnailStore
import com.myurrrjj.chronicle.core.util.ThumbnailConfig
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.domain.repository.FaceRepository
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import com.myurrrjj.chronicle.domain.usecase.GetFilteredMediaUseCase
import com.myurrrjj.chronicle.domain.usecase.GroupMediaUseCase
import com.myurrrjj.chronicle.presentation.gallery.components.DetailAction
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEffect
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryState
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryUiConfig
import com.myurrrjj.chronicle.presentation.gallery.model.Album
import com.myurrrjj.chronicle.presentation.gallery.model.GalleryTab
import com.myurrrjj.chronicle.presentation.gallery.model.OthersSelection
import com.myurrrjj.chronicle.worker.ThumbnailIndexingWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val workManager: WorkManager,
    private val mediaRepository: MediaRepository,
    private val faceRepository: FaceRepository,
    private val faceIndexingController: FaceIndexingController,
    private val settingsRepository: SettingsRepository,
    private val groupMediaUseCase: GroupMediaUseCase,
    private val getFilteredMediaUseCase: GetFilteredMediaUseCase,
    private val locationIndexingController: LocationIndexingController,
    private val searchIndexingController: SearchIndexingController,
    private val imageLoader: ImageLoader,
    private val thumbnailStore: RawThumbnailStore
) : BaseViewModel<GalleryEvent, GalleryState, GalleryEffect>() {
    private var isFirstSettingsLoad = true
    private var autoStartChecked = false

    private var regroupJob: Job? = null
    private var prefetchJob: Job? = null

    private var mediaObserverJob: Job? = null
    private val manualMediaRefresh = Channel<Unit>(Channel.CONFLATED)
    private var hasLoadedMedia = false


    private val _isOptimizingThumbnails =
        MutableStateFlow(false)

    val isOptimizingThumbnails =
        _isOptimizingThumbnails.asStateFlow()
    init {
        observeFavorites()
        observePeopleClusters()
        observeSettings()
        observeFaceIndexing()

    }

    override fun createInitialState(): GalleryState = GalleryState(
        configState = GalleryUiConfig(
            currentViewMode = ThumbnailConfig.initialViewMode
                ?: GalleryViewMode.DAY
        )
    )
    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val wasFirstLoad = isFirstSettingsLoad
                val previousMode = uiState.value.configState.currentViewMode
                val targetMode = if (wasFirstLoad) {
                    ThumbnailConfig.initialViewMode
                        ?: settings.defaultGalleryViewMode
                } else {
                    previousMode
                }

                setState {

                    copy(
                        configState = configState.copy(
                            currentViewMode = targetMode,
                            videoSeekSeconds = settings.videoSeekSeconds,
                            autoPlayVideo = settings.autoPlayVideo
                        ), faceIndexingOptions = settings.faceIndexingOptions
                    )
                }
                if (wasFirstLoad && targetMode != previousMode) {
                    regroupMedia(uiState.value.contentState.displayedMediaList, targetMode)
                }
            }
        }
    }

    private fun handleOthersSelectionChanged(selection: OthersSelection) {
        val currentState = uiState.value
        if (currentState.interactionState.othersSelection == selection) return

        setState {
            copy(
                interactionState = interactionState.withoutSelection()
                    .copy(othersSelection = selection)
            )
        }

        regroupWithFilter(viewMode = currentState.configState.currentViewMode) {
            getFilteredMediaUseCase(
                masterList = currentState.contentState.masterMediaList,
                favouriteList = currentState.contentState.favouriteMediaList,
                tab = currentState.interactionState.selectedTab,
                othersSelection = selection
            )
        }
    }

    override fun handleEvent(event: GalleryEvent) {
        when (event) {
            is GalleryEvent.LoadMedia -> fetchMedia()
            is GalleryEvent.PermissionResult -> handlePermission(event.isGranted)
            is GalleryEvent.MediaClicked -> navigateToDetail(event.mediaId)
            is GalleryEvent.OnTabSelected -> handleTabSelection(event.tab)
            is GalleryEvent.OnOthersSelectionChanged -> handleOthersSelectionChanged(event.selection)
            is GalleryEvent.OpenPerson -> openPerson(event.cluster)
            GalleryEvent.ClosePerson -> closePerson()
            is GalleryEvent.UpdatePersonName -> updatePersonName(event.clusterId, event.newName)

            is GalleryEvent.PerformMediaAction -> handleMediaAction(
                event.action, event.mediaList
            )

            is GalleryEvent.OpenInfoSheet -> openInfoSheet(event.media)

            is GalleryEvent.CloseInfoSheet -> setState { copy(infoSheetState = InfoSheetState.Closed) }
            is GalleryEvent.PrefetchMediaDetails -> prefetchMediaDetails(event.media)
            GalleryEvent.ClearPrefetchedDetails -> {
                prefetchJob?.cancel()
                setState { copy(prefetchedMediaId = null, prefetchedBundle = null) }
            }


            is GalleryEvent.OpenAlbum -> {
                val album = event.album
                setState {
                    copy(
                        interactionState = interactionState.withoutSelection()
                            .copy(openedAlbum = album)
                    )
                }
                regroupWithFilter(viewMode = uiState.value.configState.currentViewMode) {
                    uiState.value.contentState.masterMediaList.filter {
                        (it.folderName ?: "Unknown") == album.name
                    }.toPersistentList()
                }
            }

            GalleryEvent.CloseAlbum -> {
                setState {
                    copy(
                        interactionState = interactionState.withoutSelection()
                            .copy(openedAlbum = null)
                    )
                }
                regroupWithFilter(viewMode = uiState.value.configState.currentViewMode) {
                    resolveTabMediaList(uiState.value)
                }
            }

            is GalleryEvent.EnterSelectionMode -> {
                setState {
                    if (interactionState.selectionMode) {
                        this
                    } else {
                        copy(
                            interactionState = interactionState.withoutSelection()
                                .copy(selectionMode = true)
                        )
                    }


                }
            }

            GalleryEvent.ToggleRangeSelection -> {
                setState {
                    if (!interactionState.selectionMode) {
                        return@setState this
                    }

                    copy(
                        interactionState = interactionState.copy(
                            isRangeSelectionEnabled =
                                !interactionState.isRangeSelectionEnabled,
                            rangeStartMediaId = null
                        )
                    )
                }
            }

            GalleryEvent.ExitSelectionMode -> {
                setState {

                    copy(

                        interactionState = interactionState.withoutSelection()
                    )

                }
            }

            GalleryEvent.SelectAll -> {
                setState {
                    if (!interactionState.selectionMode) {
                        return@setState this
                    }
                    val allIds =
                        contentState.groupedMedia.values.flatten().map { it.id }.toPersistentSet()
                    copy(
                        interactionState = interactionState.copy(
                            selectedMediaIds = allIds, rangeStartMediaId = null
                        )
                    )
                }
            }

            GalleryEvent.ClearSelection -> {
                setState {
                    if (!interactionState.selectionMode) {
                        return@setState this
                    }
                    copy(
                        interactionState = interactionState.copy(
                            selectedMediaIds = persistentSetOf(), rangeStartMediaId = null
                        )
                    )
                }
            }

            is GalleryEvent.ToggleMediaSelection -> {
                handleMediaSelection(event.mediaId)


            }

            is GalleryEvent.ChangeViewMode -> {
                if (uiState.value.configState.currentViewMode == event.viewMode) return


                setState {
                    copy(configState = configState.copy(currentViewMode = event.viewMode))
                }
                regroupMedia(uiState.value.contentState.displayedMediaList, event.viewMode)
            }

            GalleryEvent.OpenFaceIndexingSheet -> {
                setState { copy(showFaceIndexingSheet = true) }
            }

            GalleryEvent.DismissFaceIndexingSheet -> {
                setState { copy(showFaceIndexingSheet = false) }
            }

            is GalleryEvent.StartFaceIndexing -> {
                setState { copy(showFaceIndexingSheet = false) }
                viewModelScope.launch {
                    faceIndexingController.start(event.options)
                }
            }

            GalleryEvent.PauseFaceIndexing -> {
                viewModelScope.launch { faceIndexingController.pause() }
            }

            GalleryEvent.ResumeFaceIndexing -> {
                viewModelScope.launch { faceIndexingController.resume() }
            }

            GalleryEvent.ForceStopFaceIndexing -> {
                viewModelScope.launch { faceIndexingController.forceStop() }
            }

            GalleryEvent.ResetFaceIndexing -> {
                prefetchJob?.cancel()
                setState { copy(prefetchedMediaId = null, prefetchedBundle = null) }
                viewModelScope.launch { faceIndexingController.reset() }
            }

            GalleryEvent.OnSettingsClicked -> {
                setEffect { GalleryEffect.NavigateToSettings }
            }

            GalleryEvent.OnSearchClicked -> setEffect { GalleryEffect.NavigateToSearch }
            is GalleryEvent.SetSearchMediaList -> {
                setState {
                    copy(
                        contentState = contentState.copy(
                            displayedMediaList = event.results.toImmutableList()
                        )
                    )
                }
            }

            GalleryEvent.ClearSearchMediaList -> {
                regroupWithFilter(viewMode = uiState.value.configState.currentViewMode) {
                    resolveTabMediaList(uiState.value)
                }
            }

            is GalleryEvent.UpdateActiveSharedMedia -> {
                if (uiState.value.interactionState.activeSharedMediaId != event.mediaId) {
                    setState {
                        copy(
                            interactionState = interactionState.copy(
                                activeSharedMediaId = event.mediaId
                            )
                        )
                    }
                }
            }

            GalleryEvent.NavigateToPhotoMap -> setEffect { GalleryEffect.NavigateToPhotoMap }


        }
    }

    private fun resolveTabMediaList(state: GalleryState): ImmutableList<MediaAsset> {
        return when (state.interactionState.selectedTab) {
            GalleryTab.VIDEOS -> state.contentState.masterMediaList.filter { it.isVideo }
                .toPersistentList()

            GalleryTab.OTHERS -> if (state.interactionState.othersSelection == OthersSelection.FAVOURITES) {
                state.contentState.favouriteMediaList
            } else {
                persistentListOf()
            }

            else -> state.contentState.masterMediaList
        }
    }
    private suspend fun prepareThumbnailStartup(
        media: List<MediaAsset>
    ): Boolean {

        if (
            !ThumbnailConfig.enabled ||
            ThumbnailConfig.isBenchmarkComparison ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            media.isEmpty()
        ) {
            return false
        }

        var indexingRequested = false

        try {
            val sizes = ThumbnailConfig.enabledSizes

            val needsPreparation = withContext(Dispatchers.IO) {

                media.asSequence()
                    .mapNotNull { it.thumbnailCacheKey }
                    .take(ThumbnailConfig.STARTUP_ITEMS)
                    .any { key ->
                        sizes.any { size ->
                            !thumbnailStore.isCached(key, size)
                        }
                    }
            }

            if (!needsPreparation) {
                return false
            }

            _isOptimizingThumbnails.value = true

            withTimeoutOrNull(
                ThumbnailConfig.STARTUP_TIMEOUT_MS
            ) {
                indexingRequested =
                    requestThumbnailIndexing()

                if (indexingRequested) {

                    workManager
                        .getWorkInfosForUniqueWorkFlow(
                            ThumbnailIndexingWorker.WORK_NAME
                        )
                        .first { workInfos ->

                            val startupReady = workInfos.any {
                                it.state == WorkInfo.State.RUNNING &&
                                        it.progress.getBoolean(
                                            ThumbnailIndexingWorker
                                                .KEY_STARTUP_READY,
                                            false
                                        )
                            }

                            val hasPendingWork = workInfos.any {
                                it.state == WorkInfo.State.RUNNING ||
                                        it.state == WorkInfo.State.ENQUEUED ||
                                        it.state == WorkInfo.State.BLOCKED
                            }

                            startupReady || !hasPendingWork
                        }
                }
            }

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Log.w(
                "GalleryViewModel",
                "Thumbnail startup preparation failed",
                e
            )

        } finally {
            _isOptimizingThumbnails.value = false
        }

        return indexingRequested
    }
    private suspend fun requestThumbnailIndexing(): Boolean {

        if (
            !ThumbnailConfig.enabled ||
            ThumbnailConfig.isBenchmarkComparison ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            !uiState.value.configState.hasPermission
        ) {
            return false
        }

        return try {

            val pendingQuery = WorkQuery.Builder
                .fromUniqueWorkNames(
                    listOf(ThumbnailIndexingWorker.WORK_NAME)
                )
                .addStates(
                    listOf(
                        WorkInfo.State.ENQUEUED,
                        WorkInfo.State.BLOCKED
                    )
                )
                .build()

            val pendingWork = workManager
                .getWorkInfos(pendingQuery)
                .await()

            if (pendingWork.isNotEmpty()) {
                return true
            }

            val request =
                OneTimeWorkRequestBuilder<ThumbnailIndexingWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiresStorageNotLow(true)
                            .setRequiresBatteryNotLow(true)
                            .build()
                    )
                    .build()

            workManager.enqueueUniqueWork(
                ThumbnailIndexingWorker.WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            ).result.await()

            true

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            Log.e(
                "GalleryViewModel",
                "Couldn't schedule thumbnail indexing",
                e
            )

            false
        }
    }


    private fun observePeopleClusters() {
        viewModelScope.launch {
            faceRepository.getAllClusters().collect { clusters ->
                val immutableClusters = withContext(Dispatchers.Default) {
                    clusters.toImmutableList()
                }
                setState { copy(contentState = contentState.copy(peopleClusters = immutableClusters)) }
            }
        }
    }

    private fun observeFaceIndexing() {
        viewModelScope.launch {
            faceIndexingController.progress.distinctUntilChanged { old, new ->
                old.status == new.status && old.processed == new.processed && old.total == new.total && old.facesFound == new.facesFound && old.message == new.message
            }.collect { progress ->
                setState { copy(faceIndexing = progress) }
            }
        }
    }

    private fun openPerson(cluster: PersonCluster) {
        regroupJob?.cancel()
        regroupJob = viewModelScope.launch(Dispatchers.Default) {
            val mediaIds = faceRepository.getMediaIdsForCluster(cluster.id).toHashSet()
            val viewMode = uiState.value.configState.currentViewMode
            val personMedia =
                uiState.value.contentState.masterMediaList.filter { it.id in mediaIds }
                    .toPersistentList()
            val grouped = groupMediaUseCase(personMedia, viewMode)

            setState {
                copy(
                    interactionState = interactionState.withoutSelection()
                        .copy(openedPersonCluster = cluster), contentState = contentState.copy(
                        displayedMediaList = personMedia, groupedMedia = grouped
                    )
                )
            }
        }
    }

    private fun closePerson() {
        setState {
            copy(
                interactionState = interactionState.withoutSelection()
                    .copy(openedPersonCluster = null)
            )
        }
        regroupWithFilter(viewMode = uiState.value.configState.currentViewMode) {
            resolveTabMediaList(uiState.value)
        }
    }

    private fun updatePersonName(clusterId: Long, newName: String) {
        viewModelScope.launch {
            runCatching { faceRepository.updateClusterName(clusterId, newName) }.onSuccess {
                setState {
                    val opened = interactionState.openedPersonCluster
                    copy(
                        interactionState = if (opened?.id == clusterId) {
                            interactionState.copy(openedPersonCluster = opened.copy(name = newName))

                        } else {
                            interactionState
                        }, prefetchedMediaId = null, prefetchedBundle = null
                    )
                }
            }.onFailure { error ->
                Log.e("GalleryViewModel", "Rename failed for cluster $clusterId", error)
            }
        }
    }

    private fun regroupMedia(mediaList: List<MediaAsset>, viewMode: GalleryViewMode) {
        regroupJob?.cancel()
        regroupJob = viewModelScope.launch(Dispatchers.Default) {
            val grouped = groupMediaUseCase(mediaList, viewMode)
            setState {
                copy(contentState = contentState.copy(groupedMedia = grouped))
            }
        }
    }

    private fun regroupWithFilter(
        viewMode: GalleryViewMode, filterBlock: () -> ImmutableList<MediaAsset>
    ) {
        regroupJob?.cancel()
        regroupJob = viewModelScope.launch(Dispatchers.Default) {
            val filtered = filterBlock()
            val grouped = groupMediaUseCase(filtered, viewMode)
            setState {
                copy(
                    contentState = contentState.copy(
                        displayedMediaList = filtered, groupedMedia = grouped
                    )
                )
            }
        }
    }

    private fun handleMediaAction(action: DetailAction, explicitMedia: List<MediaAsset>) {
        viewModelScope.launch(Dispatchers.Default) {
            val targetMedia = explicitMedia.ifEmpty {
                val selectedIds = uiState.value.interactionState.selectedMediaIds
                uiState.value.contentState.masterMediaList.filter { it.id in selectedIds }
            }

            if (targetMedia.isEmpty()) return@launch

            when (action) {
                DetailAction.COPY -> {
                    val uris = targetMedia.map { it.uriString }
                    setEffect { GalleryEffect.CopyMedia(uris) }
                }

                DetailAction.SHARE -> {
                    val uris = targetMedia.map { it.uriString }
                    val mimeType =
                        if (targetMedia.size == 1) targetMedia.first().mimeType else "*/*"
                    setEffect { GalleryEffect.ShareMedia(uris, mimeType) }
                }

                DetailAction.DELETE -> {
                    val uris = targetMedia.map { it.uriString }
                    setEffect { GalleryEffect.DeleteMedia(uris) }
                }

                DetailAction.FAVOURITE -> {
                    val favoriteIds = uiState.value.contentState.favoriteMediaIds
                    val allAreFavorites = targetMedia.all { it.id in favoriteIds }

                    targetMedia.forEach { media ->
                        mediaRepository.toggleFavourite(media, !allAreFavorites)
                    }
                    setEvent(GalleryEvent.ExitSelectionMode)
                }

                DetailAction.INFO -> {
                    if (targetMedia.size == 1) {
                        openInfoSheet(targetMedia.first())
                    }
                }

                DetailAction.EDIT -> {
                    if (targetMedia.size == 1) {
                        val media = targetMedia.first()
                        setEffect { GalleryEffect.EditMedia(media.uriString, media.mimeType) }
                    }
                }
            }
        }
    }

    private fun prefetchMediaDetails(media: MediaAsset) {
        val s = uiState.value
        if (s.prefetchedMediaId == media.id && s.prefetchedBundle != null) return
        prefetchJob?.cancel()
        setState { copy(prefetchedMediaId = media.id, prefetchedBundle = null) }
        prefetchJob = viewModelScope.launch {
            val bundle = runCatching {
                mediaRepository.getMediaDetailsBundle(media.id, media.uriString, media.isVideo)
            }.getOrNull()
            if (uiState.value.prefetchedMediaId == media.id) {
                setState { copy(prefetchedBundle = bundle) }
            }
        }
    }

    private fun openInfoSheet(media: MediaAsset) {
        val s = uiState.value
        val cached = s.prefetchedBundle.takeIf { s.prefetchedMediaId == media.id }
        if (cached != null) {
            setState {
                copy(
                    infoSheetState = InfoSheetState.Success(
                        media = media,
                        details = cached.details,
                        location = cached.location,
                        faces = cached.faces,
                        facesIndexed = cached.facesIndexed,
                        storagePath = cached.storagePath
                    )
                )
            }
            return
        }
        prefetchJob?.cancel()
        setState { copy(infoSheetState = InfoSheetState.Loading(media)) }
        prefetchJob = viewModelScope.launch {
            runCatching {
                mediaRepository.getMediaDetailsBundle(media.id, media.uriString, media.isVideo)
            }.onSuccess { b ->
                setState {
                    val stillLoadingThisMedia =
                        (infoSheetState as? InfoSheetState.Loading)?.media?.id == media.id
                    copy(
                        infoSheetState = if (stillLoadingThisMedia) {
                            InfoSheetState.Success(
                                media = media,
                                details = b.details,
                                location = b.location,
                                faces = b.faces,
                                facesIndexed = b.facesIndexed,
                                storagePath = b.storagePath
                            )
                        } else {
                            infoSheetState
                        }, prefetchedMediaId = media.id, prefetchedBundle = b
                    )
                }
            }.onFailure { e ->
                setState {
                    val stillLoadingThisMedia =
                        (infoSheetState as? InfoSheetState.Loading)?.media?.id == media.id
                    if (stillLoadingThisMedia) {
                        copy(
                            infoSheetState = InfoSheetState.Error(
                                media, e.message ?: "Unknown Error"
                            )
                        )
                    } else {
                        this
                    }
                }
            }
        }
    }

    fun openScopedDetail(scopeIds: List<Long>) {
        setState {
            copy(
                interactionState = interactionState.copy(
                    detailScopeIds = scopeIds.toPersistentList()
                )
            )
        }
    }

    fun clearDetailScope() {
        setState {
            copy(interactionState = interactionState.copy(detailScopeIds = null))
        }
    }


    private fun handleMediaSelection(mediaId: Long) {
        setState {
            val selection = interactionState
            if (!selection.selectionMode) return@setState this

            val selectedIds = selection.selectedMediaIds.toPersistentSet()
            val rangeStart = selection.rangeStartMediaId
            val updatedSelection = when {

                mediaId in selectedIds -> {
                    selection.copy(
                        selectedMediaIds = selectedIds.remove(mediaId),
                        rangeStartMediaId = if (rangeStart == mediaId) {
                            null
                        } else {
                            rangeStart
                        }


                    )
                }

                !selection.isRangeSelectionEnabled -> {
                    selection.copy(
                        selectedMediaIds = selectedIds.add(mediaId)
                    )
                }


                rangeStart == null -> {
                    selection.copy(
                        selectedMediaIds = selectedIds.add(mediaId), rangeStartMediaId = mediaId
                    )
                }

                else -> {
                    val orderedIds = contentState.groupedMedia.values.flatten().map { it.id }

                    val startIndex = orderedIds.indexOf(rangeStart)
                    val endIndex = orderedIds.indexOf(mediaId)
                    if (endIndex == -1) return@setState this
                    if (startIndex == -1) {
                        selection.copy(
                            selectedMediaIds = selectedIds.add(mediaId), rangeStartMediaId = mediaId
                        )
                    } else {
                        val range = orderedIds.subList(
                            minOf(startIndex, endIndex), maxOf(startIndex, endIndex) + 1
                        )
                        selection.copy(
                            selectedMediaIds = selectedIds.addAll(range),
                            rangeStartMediaId = null
                        )
                    }
                }
            }


//                    val keepSelectionMode = newSet.isNotEmpty()
            copy(
                interactionState = updatedSelection
            )
        }
    }


    private fun handleTabSelection(tab: GalleryTab) {
        val currentState = uiState.value
        if (currentState.interactionState.selectedTab == tab) return
        setState {
            copy(
                interactionState = interactionState.withoutSelection().copy(selectedTab = tab)
            )
        }
        regroupWithFilter(viewMode = currentState.configState.currentViewMode) {
            getFilteredMediaUseCase(
                masterList = currentState.contentState.masterMediaList,
                favouriteList = currentState.contentState.favouriteMediaList,
                tab = tab,
                othersSelection = currentState.interactionState.othersSelection
            )
        }
    }

    private fun handlePermission(isGranted: Boolean) {
        val hadPermission = uiState.value.configState.hasPermission
        ThumbnailConfig.mediaAccessGranted = isGranted

        if (isGranted) {
            setState {
                copy(
                    configState = configState.copy(
                        hasPermission = true, error = null
                    )
                )
            }

            fetchMedia()

            if (!hadPermission) {
                locationIndexingController.enqueue()
                locationIndexingController.ensurePeriodicRefresh()

                viewModelScope.launch {
                    try {
                        searchIndexingController.ensurePeriodicRefresh()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(
                            "GalleryViewModel", "Couldn't schedule periodic search indexing", e
                        )
                    }
                }
            }
        } else {
            mediaObserverJob?.cancel()
            mediaObserverJob = null

            manualMediaRefresh.tryReceive()

            hasLoadedMedia = false

            setState {
                copy(
                    configState = configState.copy(
                        hasPermission = false,
                        isLoading = false,
                        error = "Permission required to display media."

                    ),
                    interactionState = interactionState.withoutSelection(),
                    contentState = contentState.copy(
                        masterMediaList = persistentListOf(),
                        displayedMediaList = persistentListOf(),
                        favouriteMediaList = persistentListOf(),
                        favoriteMediaIds = persistentSetOf(),
                        groupedMedia = persistentMapOf(),
                        albums = persistentListOf()
                    )
                )
            }
            workManager.cancelUniqueWork(
                ThumbnailIndexingWorker.WORK_NAME
            )
            imageLoader.memoryCache?.clear()
        }
    }

    @OptIn(FlowPreview::class)
    private fun fetchMedia() {
        if (!uiState.value.configState.hasPermission) {
            setEffect { GalleryEffect.RequestPermission }
            return
        }

        if (mediaObserverJob?.isActive == true) {
            manualMediaRefresh.trySend(Unit)
            return
        }

        mediaObserverJob = viewModelScope.launch {
            merge(
                mediaRepository.observeMediaChanges().debounce(500L),
                manualMediaRefresh.receiveAsFlow()
            ).conflate().collect {
                refreshMedia()
            }
        }
    }


    private suspend fun refreshMedia() {

        if (!uiState.value.configState.hasPermission) {
            return
        }

        setState {
            copy(
                configState = configState.copy(
                    isLoading = !hasLoadedMedia,
                    error = null
                )
            )
        }

        try {
            val media = mediaRepository.getAllMedia().first()

            val indexingRequested = if (!hasLoadedMedia) {
                prepareThumbnailStartup(media)
            } else {
                false
            }

            if (!uiState.value.configState.hasPermission) {
                return
            }

            val stateSnapshot = uiState.value

            val (
                immutableMedia,
                processedAlbums,
                newDisplayedList,
                initialGrouped
            ) = withContext(Dispatchers.Default) {

                val immMedia = media.toImmutableList()

                val albums = immMedia
                    .groupBy {
                        it.folderName ?: "Unknown"
                    }
                    .map { (folderName, items) ->
                        Album(
                            name = folderName,
                            mediaCount = items.size,
                            coverMedia = items.first()
                        )
                    }
                    .sortedBy { it.name }
                    .toImmutableList()

                val displayed = when {

                    stateSnapshot.interactionState.openedAlbum != null -> {
                        immMedia.filter {
                            (it.folderName ?: "Unknown") ==
                                    stateSnapshot.interactionState
                                        .openedAlbum.name
                        }.toImmutableList()
                    }

                    stateSnapshot.interactionState
                        .openedPersonCluster != null -> {

                        stateSnapshot.contentState.displayedMediaList
                    }

                    else -> when (
                        stateSnapshot.interactionState.selectedTab
                    ) {

                        GalleryTab.ALL -> immMedia

                        GalleryTab.VIDEOS -> {
                            immMedia.filter {
                                it.isVideo
                            }.toImmutableList()
                        }

                        GalleryTab.ALBUMS -> persistentListOf()

                        GalleryTab.OTHERS -> {

                            if (
                                stateSnapshot.interactionState
                                    .othersSelection ==
                                OthersSelection.FAVOURITES
                            ) {

                                val favouriteIds =
                                    stateSnapshot.contentState
                                        .favoriteMediaIds

                                immMedia.filter {
                                    it.id in favouriteIds
                                }.toImmutableList()

                            } else {
                                persistentListOf()
                            }
                        }
                    }
                }

                val grouped = groupMediaUseCase(
                    displayed,
                    stateSnapshot.configState.currentViewMode
                )

                Quadruple(
                    immMedia,
                    albums,
                    displayed,
                    grouped
                )
            }

            if (!uiState.value.configState.hasPermission) {
                return
            }

            hasLoadedMedia = true

            setState {
                copy(
                    configState = configState.copy(
                        isLoading = false,
                        error = null
                    ),
                    contentState = contentState.copy(
                        masterMediaList = immutableMedia,
                        displayedMediaList = newDisplayedList,
                        groupedMedia = initialGrouped,
                        albums = processedAlbums
                    )
                )
            }

            if (!indexingRequested) {
                requestThumbnailIndexing()
            }

            requestSearchIndexing()

            if (!autoStartChecked) {
                autoStartChecked = true
                faceIndexingController.autoStartIfNeeded()
            }

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {

            Log.e(
                "GalleryViewModel",
                "Media refresh failed",
                e
            )

            setState {
                copy(
                    configState = configState.copy(
                        isLoading = false,
                        error = "Couldn't refresh the media library."
                    )
                )
            }
        }
    }
    private suspend fun requestSearchIndexing() {
        try {
            searchIndexingController.enqueue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("GalleryViewModel", "Couldn't schedule search indexing", e)
        }
    }

    private fun navigateToDetail(mediaId: Long) {

        setState {
            copy(
                interactionState = interactionState.copy(
                    activeSharedMediaId = mediaId, detailScopeIds = null
                )
            )
        }

        setEffect { GalleryEffect.NavigateToDetail(mediaId) }
    }

    private fun observeFavorites() {
        viewModelScope.launch {
            combine(
                mediaRepository.getFavorites().map { favourites ->
                favourites.map { it.id }.toSet()
            }.distinctUntilChanged().onEach {
                if (uiState.value.configState.hasPermission) {
                    requestSearchIndexing()
                }
            },
                uiState.map { it.contentState.masterMediaList }
                    .distinctUntilChanged()) { favouriteIds, media ->
                media.filter { it.id in favouriteIds }
            }.collect { favourites ->

                val stateSnapshot = uiState.value

                val isViewingFavourites =
                    stateSnapshot.interactionState.openedAlbum == null && stateSnapshot.interactionState.openedPersonCluster == null && stateSnapshot.interactionState.selectedTab == GalleryTab.OTHERS && stateSnapshot.interactionState.othersSelection == OthersSelection.FAVOURITES

                val (immutableFavourites, ids, groupedFavs) = withContext(Dispatchers.Default) {
                    val immFavs = favourites.toImmutableList()

                    val favIds = favourites.map { it.id }.toImmutableSet()

                    val grouped = if (isViewingFavourites) {
                        groupMediaUseCase(
                            immFavs, stateSnapshot.configState.currentViewMode
                        )
                    } else {
                        null
                    }

                    Triple(immFavs, favIds, grouped)
                }

                setState {
                    if (!configState.hasPermission) return@setState this
                    copy(
                        contentState = contentState.copy(
                            favouriteMediaList = immutableFavourites,
                            favoriteMediaIds = ids,
                            displayedMediaList = if (isViewingFavourites) {
                                immutableFavourites
                            } else {
                                contentState.displayedMediaList
                            },
                            groupedMedia = groupedFavs ?: contentState.groupedMedia
                        )
                    )
                }
            }
        }
    }

    private data class Quadruple<A, B, C, D>(
        val first: A, val second: B, val third: C, val fourth: D
    )
}