package com.myurrrjj.chronicle.core.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.workDataOf
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
import com.myurrrjj.chronicle.core.search.SemanticVectorStore
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingRun
import com.myurrrjj.chronicle.domain.model.IndexingState
import com.myurrrjj.chronicle.domain.model.IndexingTrigger
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.repository.FaceRepository
import com.myurrrjj.chronicle.domain.repository.IndexingHistoryRepository
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import com.myurrrjj.chronicle.worker.BackgroundCacheLaneWorker
import com.myurrrjj.chronicle.worker.FastMetadataLaneWorker
import com.myurrrjj.chronicle.worker.HeavyMlLaneWorker
import com.myurrrjj.chronicle.worker.ModelDownloadWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GalleryWorkOrchestrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
    private val settingsRepository: SettingsRepository,
    private val faceRepository: FaceRepository,
    private val mediaRepository: MediaRepository,
    private val semanticDao: SemanticDao,
    private val semanticEmbedder: SemanticEmbedder,
    private val semanticVectorStore: SemanticVectorStore,
    private val gate: MlExecutionGate,
    private val registry: BackgroundTaskRegistry,
    private val mlCpuController: MlCpuController,
    private val historyRepository: IndexingHistoryRepository
) {
    private val metadataEnqueueMutex = Mutex()

    private data class IndexingCounts(
        val peopleProcessed: Int, val peopleFaces: Int, val semanticProcessed: Int, val total: Int
    )

    private data class LaneState(
        val running: Boolean, val queued: Boolean, val failed: Boolean
    )

    private data class IndexingInputs(
        val settings: AppSettings,
        val counts: IndexingCounts,
        val lane: LaneState,
        val runs: List<IndexingRun>,
        val superBoost: Set<IndexingPipeline>
    )

    val locationProgress: Flow<LocationIndexingProgress> = registry.locationState
    val searchStatus: Flow<SearchIndexingStatus> = registry.searchState
    val history: Flow<List<IndexingRun>> = historyRepository.runs
    val superBoost: StateFlow<Set<IndexingPipeline>> = mlCpuController.superBoost

    private val indexingCounts: Flow<IndexingCounts> = combine(
        faceRepository.observeProcessedCount(),
        faceRepository.observeFaceCount(),
        semanticDao.observeProcessedCount(SemanticModelConfig.MODEL_VERSION),
        mediaRepository.observeMediaCount()
    ) { peopleProcessed, peopleFaces, semanticProcessed, total ->
        IndexingCounts(peopleProcessed, peopleFaces, semanticProcessed, total)
    }

    private val indexingLane: Flow<LaneState> = combine(
        listOf(
            workManager.getWorkInfosForUniqueWorkFlow(LANE_INDEX_AUTO),
            workManager.getWorkInfosForUniqueWorkFlow(LANE_INDEX_PERIODIC),
            workManager.getWorkInfosForUniqueWorkFlow(LANE_INDEX_BOOST)
        )
    ) { groups ->
        val auto = groups[0]
        val periodic = groups[1]
        val boost = groups[2]
        val oneTime = auto + boost
        LaneState(
            running = (auto + periodic + boost).any { it.state == WorkInfo.State.RUNNING },
            queued = oneTime.any {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
            },
            failed = oneTime.any { it.state == WorkInfo.State.FAILED })
    }

    private val indexingInputs: Flow<IndexingInputs> = combine(
        settingsRepository.settings,
        indexingCounts,
        indexingLane,
        historyRepository.runs,
        mlCpuController.superBoost
    ) { settings, counts, lane, runs, superBoost ->
        IndexingInputs(settings, counts, lane, runs, superBoost)
    }

    val indexing: Flow<Map<IndexingPipeline, IndexingProgress>> = combine(
        registry.indexing, indexingInputs
    ) { runtime, inputs ->
        mapOf(
            IndexingPipeline.PEOPLE to buildProgress(IndexingPipeline.PEOPLE, runtime, inputs),
            IndexingPipeline.SMART_SEARCH to buildProgress(
                IndexingPipeline.SMART_SEARCH, runtime, inputs
            )
        )
    }

    val modelDownloadProgress: Flow<ModelDownloadProgress> = combine(
        registry.modelDownloadState, workManager.getWorkInfosForUniqueWorkFlow(LANE_MODEL_DOWNLOAD)
    ) { tracked, infos ->
        tracked to pickActiveInfo(infos, LANE_MODEL_DOWNLOAD)
    }.map { (tracked, info) ->
        val modelLength = SemanticModelConfig.modelFile(context).length()
        val downloaded = SemanticModelConfig.isModelDownloaded(context)
        val workerRunning = info?.state == WorkInfo.State.RUNNING
        val workerQueued =
            info?.state == WorkInfo.State.ENQUEUED || info?.state == WorkInfo.State.BLOCKED
        val workerFailed = info?.state == WorkInfo.State.FAILED

        val status = when {
            downloaded -> ModelDownloadStatus.DOWNLOADED
            workerFailed -> ModelDownloadStatus.FAILED
            workerRunning -> ModelDownloadStatus.DOWNLOADING
            workerQueued -> ModelDownloadStatus.QUEUED
            tracked.status == ModelDownloadStatus.FAILED -> ModelDownloadStatus.FAILED
            else -> ModelDownloadStatus.NOT_DOWNLOADED
        }

        ModelDownloadProgress(
            status = status,
            bytesDownloaded = if (downloaded) modelLength else tracked.bytesDownloaded,
            totalBytes = if (downloaded) {
                maxOf(tracked.totalBytes, modelLength)
            } else {
                tracked.totalBytes
            },
            error = if (status == ModelDownloadStatus.FAILED) tracked.error else null
        )
    }

    suspend fun enqueueFastMetadataSync(forceScan: Boolean = false) {
        metadataEnqueueMutex.withLock {
            val pendingQuery = WorkQuery.Builder.fromUniqueWorkNames(listOf(LANE_FAST_METADATA))
                .addStates(listOf(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED)).build()

            if (workManager.getWorkInfos(pendingQuery).await().isNotEmpty()) {
                return@withLock
            }

            val request = OneTimeWorkRequestBuilder<FastMetadataLaneWorker>().setInputData(
                workDataOf(FastMetadataLaneWorker.KEY_FORCE_SCAN to forceScan)
            ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()

            workManager.enqueueUniqueWork(
                LANE_FAST_METADATA, ExistingWorkPolicy.APPEND_OR_REPLACE, request
            ).result.await()
        }
    }

    suspend fun ensurePeriodicMetadataSync() {
        val request = PeriodicWorkRequestBuilder<FastMetadataLaneWorker>(
            12, TimeUnit.HOURS
        ).setInitialDelay(
            12, TimeUnit.HOURS
        ).setInputData(workDataOf(FastMetadataLaneWorker.KEY_FORCE_SCAN to true)).setConstraints(
            Constraints.Builder().setRequiresBatteryNotLow(true).build()
        ).build()

        workManager.enqueueUniquePeriodicWork(
            LANE_FAST_METADATA_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request
        ).result.await()
    }

    fun enqueueBackgroundCache(
        runThumbnails: Boolean = true, runLocations: Boolean = true
    ) {
        val request = OneTimeWorkRequestBuilder<BackgroundCacheLaneWorker>().setInputData(
            workDataOf(
                BackgroundCacheLaneWorker.KEY_RUN_THUMBNAILS to runThumbnails,
                BackgroundCacheLaneWorker.KEY_RUN_LOCATIONS to runLocations
            )
        ).setConstraints(
            Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true)
                .build()
        ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()

        workManager.enqueueUniqueWork(
            LANE_BACKGROUND_CACHE, ExistingWorkPolicy.KEEP, request
        )
    }

    fun ensurePeriodicBackgroundCache() {
        val request = PeriodicWorkRequestBuilder<BackgroundCacheLaneWorker>(
            12, TimeUnit.HOURS
        ).setInputData(
            workDataOf(
                BackgroundCacheLaneWorker.KEY_RUN_THUMBNAILS to false,
                BackgroundCacheLaneWorker.KEY_RUN_LOCATIONS to true
            )
        ).setConstraints(
            Constraints.Builder().setRequiresBatteryNotLow(true).build()
        ).build()

        workManager.enqueueUniquePeriodicWork(
            LANE_BACKGROUND_CACHE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    suspend fun onAppOpened() {
        ensurePeriodicIndexing()
        enqueueAutoSlice(IndexingTrigger.APP_OPEN)
    }

    suspend fun ensurePeriodicIndexing() {
        val settings = settingsRepository.settings.first()
        val request = PeriodicWorkRequestBuilder<HeavyMlLaneWorker>(
            PERIODIC_INDEX_INTERVAL_HOURS, TimeUnit.HOURS, PERIODIC_INDEX_FLEX_HOURS, TimeUnit.HOURS
        ).setInitialDelay(
            PERIODIC_INDEX_INITIAL_DELAY_MINUTES.random().toLong(), TimeUnit.MINUTES
        ).setInputData(
            workDataOf(
                HeavyMlLaneWorker.KEY_PIPELINES to ALL_PIPELINES.joinToString(",") { it.name },
                HeavyMlLaneWorker.KEY_TRIGGER to IndexingTrigger.PERIODIC.name
            )
        ).setConstraints(indexingConstraints(settings.indexing)).build()

        workManager.enqueueUniquePeriodicWork(
            LANE_INDEX_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    suspend fun enqueueAutoSlice(trigger: IndexingTrigger) {
        if (gate.isHeavyMlActive.value) return
        if (!hasPendingIndexingWork()) return
        val settings = settingsRepository.settings.first()
        val request = heavyMlRequest(
            pipelines = ALL_PIPELINES,
            trigger = trigger,
            constraints = indexingConstraints(settings.indexing)
        )
        workManager.enqueueUniqueWork(LANE_INDEX_AUTO, ExistingWorkPolicy.REPLACE, request)
    }

    suspend fun updateIndexingPreferences(preferences: IndexingPreferences) {
        settingsRepository.setPauseOnLowBattery(preferences.pauseOnLowBattery)
        settingsRepository.setPauseOnLowStorage(preferences.pauseOnLowStorage)
        settingsRepository.setBoostWhileCharging(preferences.boostWhileCharging)
        ensurePeriodicIndexing()
    }

    suspend fun startSuperBoost(pipelines: Set<IndexingPipeline>) {
        val settings = settingsRepository.settings.first()
        val allowed = pipelines.filter { pipeline ->
            pipeline == IndexingPipeline.PEOPLE || (settings.semanticSearchEnabled && SemanticModelConfig.isModelDownloaded(
                context
            ))
        }.toSet()
        if (allowed.isEmpty()) return

        gate.requestPreempt()
        mlCpuController.setSuperBoost(allowed)
        workManager.cancelUniqueWork(LANE_INDEX_AUTO)

        val request = heavyMlRequest(
            pipelines = allowed,
            trigger = IndexingTrigger.SUPER_BOOST,
            constraints = Constraints.NONE
        )
        workManager.enqueueUniqueWork(LANE_INDEX_BOOST, ExistingWorkPolicy.REPLACE, request)
    }

    fun stopSuperBoost() {
        mlCpuController.clearSuperBoost()
        gate.clearPreempt()
        workManager.cancelUniqueWork(LANE_INDEX_BOOST)
    }

    suspend fun onSmartSearchEnabled() {
        ensurePeriodicIndexing()
        enqueueAutoSlice(IndexingTrigger.SWITCHED_ON)
    }

    suspend fun onSemanticModelDownloaded() {
        if (!settingsRepository.consumeSemanticStartPending()) return
        val settings = settingsRepository.settings.first()
        if (!settings.semanticSearchEnabled) return
        ensurePeriodicIndexing()
        enqueueAutoSlice(IndexingTrigger.MODEL_READY)
    }

    suspend fun resetPeopleIndex() {
        workManager.cancelUniqueWork(LANE_INDEX_AUTO).result.await()
        gate.withHeavyMlLock {
            faceRepository.resetFaceIndexing()
        }
        registry.reset(IndexingPipeline.PEOPLE)
    }

    suspend fun reindexSmartSearch() {
        settingsRepository.bumpSemanticGeneration()
        workManager.cancelUniqueWork(LANE_INDEX_AUTO).result.await()
        gate.withHeavyMlLock {
            semanticDao.clearAllSemanticData()
            semanticVectorStore.clear()
        }
        registry.reset(IndexingPipeline.SMART_SEARCH)
        enqueueAutoSlice(IndexingTrigger.REINDEX)
    }

    suspend fun deleteSmartSearchData() {
        settingsRepository.setSemanticSearchEnabled(false)
        settingsRepository.setSemanticStartPending(false)
        settingsRepository.bumpSemanticGeneration()
        workManager.cancelUniqueWork(LANE_MODEL_DOWNLOAD).result.await()
        workManager.cancelUniqueWork(LANE_INDEX_AUTO).result.await()
        gate.withHeavyMlLock {
            semanticEmbedder.close()
            semanticDao.clearAllSemanticData()
            semanticVectorStore.clear()
            val modelFile = SemanticModelConfig.modelFile(context)
            val tempFile = SemanticModelConfig.tempDownloadFile(context)
            val markerFile = SemanticModelConfig.verifiedMarkerFile(context)
            runCatching { if (modelFile.exists()) modelFile.delete() }
            runCatching { if (tempFile.exists()) tempFile.delete() }
            runCatching { if (markerFile.exists()) markerFile.delete() }
        }
        registry.reset(IndexingPipeline.SMART_SEARCH)
        registry.resetModelDownload()
    }

    suspend fun clearHistory() {
        historyRepository.clear()
    }

    suspend fun startModelDownload(wifiOnly: Boolean) {
        settingsRepository.setSemanticDownloadWifiOnly(wifiOnly)
        registry.queueModelDownload()
        enqueueModelDownload(wifiOnly)
    }

    fun cancelModelDownload() {
        workManager.cancelUniqueWork(LANE_MODEL_DOWNLOAD)
        registry.resetModelDownload()
    }

    fun cancelAllMediaWork() {
        workManager.cancelUniqueWork(LANE_FAST_METADATA)
        workManager.cancelUniqueWork(LANE_FAST_METADATA_PERIODIC)
        workManager.cancelUniqueWork(LANE_BACKGROUND_CACHE)
        workManager.cancelUniqueWork(LANE_BACKGROUND_CACHE_PERIODIC)
        workManager.cancelUniqueWork(LANE_INDEX_AUTO)
        workManager.cancelUniqueWork(LANE_INDEX_PERIODIC)
        workManager.cancelUniqueWork(LANE_INDEX_BOOST)
        workManager.cancelUniqueWork(LANE_MODEL_DOWNLOAD)
        mlCpuController.clearSuperBoost()
        gate.clearPreempt()
    }

    private suspend fun enqueueModelDownload(wifiOnly: Boolean) {
        val network = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>().setConstraints(
            Constraints.Builder().setRequiredNetworkType(network).build()
        ).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(LANE_MODEL_DOWNLOAD).build()

        workManager.enqueueUniqueWork(
            LANE_MODEL_DOWNLOAD, ExistingWorkPolicy.REPLACE, request
        ).result.await()
    }

    private fun heavyMlRequest(
        pipelines: Set<IndexingPipeline>, trigger: IndexingTrigger, constraints: Constraints
    ): OneTimeWorkRequest = OneTimeWorkRequestBuilder<HeavyMlLaneWorker>().setInputData(
        workDataOf(
            HeavyMlLaneWorker.KEY_PIPELINES to pipelines.joinToString(",") { it.name },
            HeavyMlLaneWorker.KEY_TRIGGER to trigger.name
        )
    ).setConstraints(constraints).build()

    private fun indexingConstraints(preferences: IndexingPreferences): Constraints =
        Constraints.Builder().setRequiresBatteryNotLow(preferences.pauseOnLowBattery)
            .setRequiresStorageNotLow(preferences.pauseOnLowStorage).build()

    private suspend fun hasPendingIndexingWork(): Boolean {
        val settings = settingsRepository.settings.first()
        val total = mediaRepository.observeMediaCount().first()
        val peopleProcessed = faceRepository.observeProcessedCount().first()
        val semanticProcessed =
            semanticDao.observeProcessedCount(SemanticModelConfig.MODEL_VERSION).first()
        val semanticFailed = semanticDao.getPermanentFailureCount(SemanticModelConfig.MODEL_VERSION)

        val peoplePending =
            total > peopleProcessed || settings.faceVideoKeyframeVersion < VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION

        val smartSearchPending =
            settings.semanticSearchEnabled && SemanticModelConfig.isModelDownloaded(context) && (total > semanticProcessed + semanticFailed || settings.semanticVideoKeyframeVersion < VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION)
        return peoplePending || smartSearchPending
    }

    private fun buildProgress(
        pipeline: IndexingPipeline,
        runtime: Map<IndexingPipeline, IndexingProgress>,
        inputs: IndexingInputs
    ): IndexingProgress {
        val tracked = runtime[pipeline] ?: IndexingProgress(pipeline = pipeline)
        val processedFromDb = when (pipeline) {
            IndexingPipeline.PEOPLE -> inputs.counts.peopleProcessed
            IndexingPipeline.SMART_SEARCH -> inputs.counts.semanticProcessed
        }
        val total = if (inputs.counts.total > 0) inputs.counts.total else tracked.total
        val ready =
            pipeline == IndexingPipeline.PEOPLE || (inputs.settings.semanticSearchEnabled && SemanticModelConfig.isModelDownloaded(
                context
            ))
        val live = ready && inputs.lane.running && tracked.state == IndexingState.RUNNING
        val processed = if (live) maxOf(tracked.processed, processedFromDb) else processedFromDb

        val state = when {
            !ready -> IndexingState.IDLE
            live -> IndexingState.RUNNING
            tracked.state == IndexingState.FAILED && !inputs.lane.running -> IndexingState.FAILED
            inputs.lane.queued -> IndexingState.QUEUED
            total in 1..processed -> IndexingState.COMPLETED
            processed > 0 -> IndexingState.WAITING
            else -> IndexingState.IDLE
        }

        return tracked.copy(
            pipeline = pipeline,
            state = state,
            processed = if (total > 0) processed.coerceIn(0, total) else processed,
            total = total,
            facesFound = if (pipeline == IndexingPipeline.PEOPLE) inputs.counts.peopleFaces else 0,
            currentItem = if (live) tracked.currentItem else null,
            message = when (state) {
                IndexingState.WAITING -> tracked.message ?: "Will continue on its own"
                IndexingState.FAILED -> tracked.message ?: "Indexing stopped unexpectedly"
                IndexingState.RUNNING, IndexingState.QUEUED -> tracked.message
                else -> null
            },
            superBoost = pipeline in inputs.superBoost && inputs.lane.running,
            lastRun = inputs.runs.firstOrNull { it.pipeline == pipeline })
    }

    private fun pickActiveInfo(infos: List<WorkInfo>, tag: String): WorkInfo? {
        val tagged = infos.filter { it.tags.contains(tag) }
        return tagged.firstOrNull { it.state == WorkInfo.State.RUNNING } ?: tagged.firstOrNull {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
        } ?: tagged.firstOrNull { it.state == WorkInfo.State.FAILED } ?: tagged.lastOrNull()
    }

    companion object {
        const val LANE_FAST_METADATA = "chronicle_fast_metadata"
        const val LANE_FAST_METADATA_PERIODIC = "chronicle_fast_metadata_periodic"
        const val LANE_BACKGROUND_CACHE = "chronicle_background_cache"
        const val LANE_BACKGROUND_CACHE_PERIODIC = "chronicle_background_cache_periodic"
        const val LANE_INDEX_AUTO = "chronicle_index_auto"
        const val LANE_INDEX_PERIODIC = "chronicle_index_periodic"
        const val LANE_INDEX_BOOST = "chronicle_index_boost"
        const val LANE_MODEL_DOWNLOAD = "chronicle_model_download"
        const val PERIODIC_INDEX_INTERVAL_HOURS = 2L
        const val PERIODIC_INDEX_FLEX_HOURS = 1L
        val PERIODIC_INDEX_INITIAL_DELAY_MINUTES = 15..45
        val ALL_PIPELINES = setOf(IndexingPipeline.PEOPLE, IndexingPipeline.SMART_SEARCH)
    }
}