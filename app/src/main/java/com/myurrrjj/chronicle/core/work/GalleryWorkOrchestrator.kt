package com.myurrrjj.chronicle.core.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.workDataOf
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.domain.model.FaceIndexingOptions
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.FaceIndexingSchedule
import com.myurrrjj.chronicle.domain.model.FaceIndexingStatus
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.model.SemanticIndexingProgress
import com.myurrrjj.chronicle.domain.model.SemanticIndexingStatus
import com.myurrrjj.chronicle.domain.repository.FaceRepository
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
    private val registry: BackgroundTaskRegistry
) {
    private val metadataEnqueueMutex = Mutex()

    private data class FaceSnapshot(
        val tracked: FaceIndexingProgress,
        val paused: Boolean,
        val options: FaceIndexingOptions,
        val processed: Int,
        val faces: Int,
        val total: Int
    )

    private data class SemanticSnapshot(
        val tracked: SemanticIndexingProgress,
        val paused: Boolean,
        val processed: Int,
        val total: Int
    )

    val tasksSnapshot: StateFlow<BackgroundTasksSnapshot> = registry.snapshot
    val locationProgress: Flow<LocationIndexingProgress> = registry.locationState
    val searchStatus: Flow<SearchIndexingStatus> = registry.searchState
    val faceProgress: Flow<FaceIndexingProgress> = combine(
        registry.faceState,
        settingsRepository.settings,
        faceRepository.observeProcessedCount(),
        faceRepository.observeFaceCount(),
        mediaRepository.observeMediaCount()
    ) { tracked, settings, processed, faces, total ->
        FaceSnapshot(
            tracked = tracked,
            paused = settings.faceIndexingPaused,
            options = settings.faceIndexingOptions,
            processed = processed,
            faces = faces,
            total = total
        )
    }.combine(workManager.getWorkInfosForUniqueWorkFlow(LANE_HEAVY_ML)) { snapshot, infos ->
        snapshot.toProgress(pickActiveInfo(infos, TAG_HEAVY_FACES))
    }

    val modelDownloadProgress: Flow<ModelDownloadProgress> = combine(
        registry.modelDownloadState,
        workManager.getWorkInfosForUniqueWorkFlow(LANE_MODEL_DOWNLOAD)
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

    val semanticProgress: Flow<SemanticIndexingProgress> = combine(
        registry.semanticState,
        settingsRepository.settings,
        semanticDao.observeProcessedCount(SemanticModelConfig.MODEL_VERSION),
        mediaRepository.observeMediaCount()
    ) { tracked, settings, processed, total ->
        SemanticSnapshot(
            tracked = tracked,
            paused = settings.semanticIndexingPaused,
            processed = processed,
            total = total
        )
    }.combine(workManager.getWorkInfosForUniqueWorkFlow(LANE_HEAVY_ML)) { snapshot, infos ->
        snapshot.toProgress(pickActiveInfo(infos, TAG_HEAVY_SEMANTIC))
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
        val request =
            PeriodicWorkRequestBuilder<FastMetadataLaneWorker>(12, TimeUnit.HOURS).setInitialDelay(
                12,
                TimeUnit.HOURS
            ).setInputData(workDataOf(FastMetadataLaneWorker.KEY_FORCE_SCAN to true))
                .setConstraints(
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
        val request =
            PeriodicWorkRequestBuilder<BackgroundCacheLaneWorker>(12, TimeUnit.HOURS).setInputData(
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

    suspend fun startFaceIndexing(options: FaceIndexingOptions) {
        settingsRepository.updateFaceIndexingOptions(options)
        settingsRepository.setFaceIndexingPaused(false)
        registry.setFaceStatus(FaceIndexingStatus.QUEUED, "Preparing…")
        enqueueHeavyMlFaces(options)
    }

    suspend fun resumeFaceIndexing() {
        val options = settingsRepository.settings.first().faceIndexingOptions
        settingsRepository.setFaceIndexingPaused(false)
        registry.setFaceStatus(FaceIndexingStatus.QUEUED, "Resuming…")
        enqueueHeavyMlFaces(options)
    }

    suspend fun pauseFaceIndexing() {
        settingsRepository.setFaceIndexingPaused(true)
        registry.requestFacePause()
    }

    suspend fun forceStopFaceIndexing() {
        settingsRepository.setFaceIndexingPaused(true)
        registry.setFaceStatus(FaceIndexingStatus.PAUSED, "Stopped")
        workManager.cancelUniqueWork(LANE_HEAVY_ML)
    }

    suspend fun resetFaceIndexing() {
        workManager.cancelUniqueWork(LANE_HEAVY_ML)
        settingsRepository.setFaceIndexingPaused(false)
        faceRepository.resetFaceIndexing()
        registry.resetFace()
    }

    suspend fun updateFaceIndexingOptions(options: FaceIndexingOptions) {
        settingsRepository.updateFaceIndexingOptions(options)
    }

    suspend fun autoStartFaceIndexingIfNeeded() {
        val settings = settingsRepository.settings.first()
        if (settings.faceIndexingPaused) return
        if (settings.faceIndexingOptions.schedule != FaceIndexingSchedule.ON_APP_OPEN) return
        if (hasRunningHeavyMlWork()) return

        val current = faceProgress.first()
        if (current.pending <= 0) return

        registry.setFaceStatus(FaceIndexingStatus.QUEUED, "Resuming…")
        enqueueHeavyMlFaces(settings.faceIndexingOptions)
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

    suspend fun deleteSemanticModelAndIndex() {
        workManager.cancelUniqueWork(LANE_MODEL_DOWNLOAD)
        workManager.cancelUniqueWork(LANE_HEAVY_ML)
        settingsRepository.setSemanticIndexingPaused(false)
        semanticDao.clearAllSemanticData()
        semanticEmbedder.close()
        val modelFile = SemanticModelConfig.modelFile(context)
        val tempFile = SemanticModelConfig.tempDownloadFile(context)
        runCatching { if (modelFile.exists()) modelFile.delete() }
        runCatching { if (tempFile.exists()) tempFile.delete() }
        registry.resetModelDownload()
        registry.resetSemantic()
    }

    suspend fun startSemanticIndexing() {
        if (!SemanticModelConfig.isModelDownloaded(context)) {
            registry.setSemanticStatus(
                SemanticIndexingStatus.PAUSED, "Download the Smart Search model first."
            )
            return
        }
        settingsRepository.setSemanticIndexingPaused(false)
        registry.setSemanticStatus(SemanticIndexingStatus.QUEUED, "Preparing…")
        enqueueSemanticIndexing()
    }

    suspend fun resumeSemanticIndexing() {
        if (!SemanticModelConfig.isModelDownloaded(context)) {
            registry.setSemanticStatus(
                SemanticIndexingStatus.PAUSED, "Download the Smart Search model first."
            )
            return
        }
        settingsRepository.setSemanticIndexingPaused(false)
        registry.setSemanticStatus(SemanticIndexingStatus.QUEUED, "Resuming…")
        enqueueSemanticIndexing()
    }

    suspend fun pauseSemanticIndexing() {
        settingsRepository.setSemanticIndexingPaused(true)
        registry.requestSemanticPause()
    }

    suspend fun resetSemanticIndexing() {
        workManager.cancelUniqueWork(LANE_HEAVY_ML).result.await()
        settingsRepository.setSemanticIndexingPaused(false)
        semanticDao.clearAllSemanticData()
        registry.resetSemantic()
    }

    fun cancelAllMediaWork() {
        workManager.cancelUniqueWork(LANE_FAST_METADATA)
        workManager.cancelUniqueWork(LANE_FAST_METADATA_PERIODIC)
        workManager.cancelUniqueWork(LANE_BACKGROUND_CACHE)
        workManager.cancelUniqueWork(LANE_BACKGROUND_CACHE_PERIODIC)
        workManager.cancelUniqueWork(LANE_HEAVY_ML)
        workManager.cancelUniqueWork(LANE_MODEL_DOWNLOAD)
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

    private suspend fun enqueueSemanticIndexing() {
        if (hasRunningHeavyMlWork()) {
            registry.setSemanticStatus(
                SemanticIndexingStatus.PAUSED,
                "Another indexing job is running. Try again when it finishes."
            )
            return
        }

        val schedule = settingsRepository.settings.first().semanticIndexingSchedule
        val request = OneTimeWorkRequestBuilder<HeavyMlLaneWorker>().setInputData(
            workDataOf(
                HeavyMlLaneWorker.KEY_RUN_FACES to false,
                HeavyMlLaneWorker.KEY_RUN_SEMANTIC to true
            )
        ).setConstraints(buildSemanticConstraints(schedule)).addTag(LANE_HEAVY_ML)
            .addTag(TAG_HEAVY_SEMANTIC).build()

        workManager.enqueueUniqueWork(
            LANE_HEAVY_ML, ExistingWorkPolicy.REPLACE, request
        ).result.await()
    }

    private fun buildSemanticConstraints(schedule: FaceIndexingSchedule): Constraints {
        val needsCharging =
            schedule == FaceIndexingSchedule.WHILE_CHARGING || schedule == FaceIndexingSchedule.WHEN_IDLE
        val needsIdle = schedule == FaceIndexingSchedule.WHEN_IDLE

        return Constraints.Builder().setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true).setRequiresCharging(needsCharging)
            .setRequiresDeviceIdle(needsIdle).build()
    }

    private suspend fun enqueueHeavyMlFaces(options: FaceIndexingOptions) {
        if (hasRunningHeavyMlWork()) return

        val request = OneTimeWorkRequestBuilder<HeavyMlLaneWorker>().setInputData(
            workDataOf(
                HeavyMlLaneWorker.KEY_RUN_FACES to true,
                HeavyMlLaneWorker.KEY_RUN_SEMANTIC to false
            )
        ).setConstraints(buildHeavyMlConstraints(options)).addTag(LANE_HEAVY_ML)
            .addTag(TAG_HEAVY_FACES).build()

        workManager.enqueueUniqueWork(
            LANE_HEAVY_ML, ExistingWorkPolicy.REPLACE, request
        )
    }

    private fun buildHeavyMlConstraints(options: FaceIndexingOptions): Constraints {
        val needsCharging =
            options.schedule == FaceIndexingSchedule.WHILE_CHARGING || options.schedule == FaceIndexingSchedule.WHEN_IDLE
        val needsIdle = options.schedule == FaceIndexingSchedule.WHEN_IDLE

        return Constraints.Builder().setRequiresBatteryNotLow(options.pauseOnLowBattery)
            .setRequiresStorageNotLow(options.pauseOnLowStorage).setRequiresCharging(needsCharging)
            .setRequiresDeviceIdle(needsIdle).build()
    }

    private suspend fun hasRunningHeavyMlWork(): Boolean =
        workManager.getWorkInfosForUniqueWorkFlow(LANE_HEAVY_ML).first()
            .any {
                it.state == WorkInfo.State.RUNNING ||
                        it.state == WorkInfo.State.ENQUEUED ||
                        it.state == WorkInfo.State.BLOCKED
            }

    private fun pickActiveInfo(infos: List<WorkInfo>, tag: String): WorkInfo? {
        val tagged = infos.filter { it.tags.contains(tag) }
        return tagged.firstOrNull { it.state == WorkInfo.State.RUNNING }
            ?: tagged.firstOrNull {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
            }
            ?: tagged.firstOrNull { it.state == WorkInfo.State.FAILED }
            ?: tagged.lastOrNull()
    }

    private fun SemanticSnapshot.toProgress(info: WorkInfo?): SemanticIndexingProgress {
        val workerRunning = info?.state == WorkInfo.State.RUNNING
        val workerQueued =
            info?.state == WorkInfo.State.ENQUEUED || info?.state == WorkInfo.State.BLOCKED
        val workerFailed = info?.state == WorkInfo.State.FAILED

        val live = workerRunning &&
                (tracked.status == SemanticIndexingStatus.RUNNING || tracked.status == SemanticIndexingStatus.PAUSING)

        val effectiveProcessed = if (live) maxOf(tracked.processed, processed) else processed
        val effectiveTotal = if (total > 0) total else tracked.total

        val status = when {
            workerRunning && tracked.status == SemanticIndexingStatus.PAUSING -> SemanticIndexingStatus.PAUSING
            workerRunning -> SemanticIndexingStatus.RUNNING
            workerFailed -> SemanticIndexingStatus.FAILED
            workerQueued && !paused -> SemanticIndexingStatus.QUEUED
            paused -> SemanticIndexingStatus.PAUSED
            effectiveTotal in 1..effectiveProcessed -> SemanticIndexingStatus.COMPLETED
            effectiveProcessed > 0 -> SemanticIndexingStatus.PAUSED
            else -> SemanticIndexingStatus.IDLE
        }

        return SemanticIndexingProgress(
            status = status,
            processed = if (effectiveTotal > 0) {
                effectiveProcessed.coerceIn(0, effectiveTotal)
            } else {
                effectiveProcessed
            },
            total = effectiveTotal,
            currentItem = if (live) tracked.currentItem else null,
            message = when {
                status == SemanticIndexingStatus.PAUSING -> "Finishing the current batch…"
                status == SemanticIndexingStatus.QUEUED -> "Waiting for charging / idle"
                status == SemanticIndexingStatus.FAILED -> tracked.message
                    ?: "Indexing stopped unexpectedly"

                status == SemanticIndexingStatus.PAUSED -> tracked.message
                live -> tracked.message
                else -> null
            }
        )
    }

    private fun FaceSnapshot.toProgress(info: WorkInfo?): FaceIndexingProgress {
        val workerRunning = info?.state == WorkInfo.State.RUNNING
        val workerQueued =
            info?.state == WorkInfo.State.ENQUEUED || info?.state == WorkInfo.State.BLOCKED
        val workerFailed = info?.state == WorkInfo.State.FAILED

        val live =
            workerRunning && (tracked.status == FaceIndexingStatus.RUNNING || tracked.status == FaceIndexingStatus.PAUSING)

        val effectiveProcessed = if (live) maxOf(tracked.processed, processed) else processed
        val effectiveTotal = if (total > 0) total else tracked.total

        val status = when {
            workerRunning && tracked.status == FaceIndexingStatus.PAUSING -> FaceIndexingStatus.PAUSING
            workerRunning -> FaceIndexingStatus.RUNNING
            workerFailed -> FaceIndexingStatus.FAILED
            workerQueued && !paused -> FaceIndexingStatus.QUEUED
            paused -> FaceIndexingStatus.PAUSED
            effectiveTotal in 1..effectiveProcessed -> FaceIndexingStatus.COMPLETED
            effectiveProcessed > 0 -> FaceIndexingStatus.PAUSED
            else -> FaceIndexingStatus.IDLE
        }

        return FaceIndexingProgress(
            status = status,
            processed = if (effectiveTotal > 0) {
                effectiveProcessed.coerceIn(0, effectiveTotal)
            } else {
                effectiveProcessed
            },
            total = effectiveTotal,
            facesFound = faces,
            currentItem = if (live) tracked.currentItem else null,
            message = when {
                status == FaceIndexingStatus.PAUSING -> "Finishing the current batch…"
                status == FaceIndexingStatus.QUEUED -> "Waiting for charging / idle"
                status == FaceIndexingStatus.FAILED -> tracked.message
                    ?: "Indexing stopped unexpectedly"

                live -> tracked.message
                else -> null
            }
        )
    }

    companion object {
        const val LANE_FAST_METADATA = "chronicle_fast_metadata"
        const val LANE_FAST_METADATA_PERIODIC = "chronicle_fast_metadata_periodic"
        const val LANE_BACKGROUND_CACHE = "chronicle_background_cache"
        const val LANE_BACKGROUND_CACHE_PERIODIC = "chronicle_background_cache_periodic"
        const val LANE_HEAVY_ML = "chronicle_heavy_ml"
        const val LANE_MODEL_DOWNLOAD = "chronicle_model_download"
        const val TAG_HEAVY_FACES = "heavy_ml_faces"
        const val TAG_HEAVY_SEMANTIC = "heavy_ml_semantic"
    }
}