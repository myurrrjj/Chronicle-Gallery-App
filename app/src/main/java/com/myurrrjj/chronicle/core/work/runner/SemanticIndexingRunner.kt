package com.myurrrjj.chronicle.core.work.runner

import android.content.ContentResolver
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.ml.MlCpuMode
import com.myurrrjj.chronicle.core.ml.MlCpuProfile
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
import com.myurrrjj.chronicle.core.search.SemanticVectorStore
import com.myurrrjj.chronicle.core.util.BitmapLoader
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.data.local.entity.SemanticEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.SemanticProcessingStatusEntity
import com.myurrrjj.chronicle.domain.model.IndexingOutcome
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingRun
import com.myurrrjj.chronicle.domain.model.IndexingTrigger
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.repository.IndexingHistoryRepository
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SemanticIndexingRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val semanticDao: SemanticDao,
    private val semanticEmbedder: SemanticEmbedder,
    private val videoKeyframeExtractor: VideoKeyframeExtractor,
    private val registry: BackgroundTaskRegistry,
    private val gate: MlExecutionGate,
    private val mlCpuController: MlCpuController,
    private val contentResolver: ContentResolver,
    private val historyRepository: IndexingHistoryRepository,
    private val semanticVectorStore: SemanticVectorStore
) {
    private data class SemanticItemResult(
        val embeddings: List<SemanticEmbeddingEntity>,
        val status: SemanticProcessingStatusEntity,
        val deletesExisting: Boolean = true
    )

    private sealed interface ItemOutcome {
        data class Done(val result: SemanticItemResult) : ItemOutcome
        object Interrupted : ItemOutcome
        object Failed : ItemOutcome
    }


    suspend fun run(
        runAttemptCount: Int,
        trigger: IndexingTrigger,
        sliceBudgetMs: Long = 0L,
        onProgressNotification: suspend (text: String, processed: Int, total: Int) -> Unit
    ): RunnerOutcome {
        val startedAtMs = System.currentTimeMillis()
        var processedThisRun = 0
        var total = 0
        var kind = IndexingOutcome.COMPLETED
        var note: String? = null

        suspend fun finish(outcome: RunnerOutcome): RunnerOutcome {
            if (processedThisRun > 0 || kind != IndexingOutcome.COMPLETED) {
                historyRepository.record(
                    IndexingRun(
                        id = startedAtMs,
                        pipeline = IndexingPipeline.SMART_SEARCH,
                        trigger = trigger,
                        startedAtMs = startedAtMs,
                        endedAtMs = System.currentTimeMillis(),
                        processed = processedThisRun,
                        total = total,
                        outcome = kind,
                        note = note
                    )
                )
            }
            return outcome
        }

        try {
            val settings = settingsRepository.settings.first()
            if (!settings.semanticSearchEnabled || !SemanticModelConfig.isModelDownloaded(context)) {
                return RunnerOutcome.SUCCESS
            }

            onProgressNotification("Preparing your library…", 0, 0)

            val allMedia = mediaRepository.getAllMedia().first()
            var meanDirty = false
            val alreadyProcessedIds =
                semanticDao.getProcessedMediaIds(SemanticModelConfig.MODEL_VERSION).toMutableSet()
            if (settings.semanticVideoKeyframeVersion < VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION) {
                val videoIds =
                    allMedia.filter { it.isVideo && it.id in alreadyProcessedIds }.map { it.id }
                videoIds.chunked(500).forEach {
                    semanticDao.deleteStatusesForMediaIds(it)
                    semanticDao.deleteEmbeddingsForMediaIds(it)
                }
                alreadyProcessedIds.removeAll(videoIds.toSet())
                if (videoIds.isNotEmpty()) meanDirty = true
                settingsRepository.setSemanticVideoKeyframeVersion(VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION)
            }
            val statusSnapshot = semanticDao.getStatusSnapshot(SemanticModelConfig.MODEL_VERSION)
                .associateBy { it.mediaId }

            if (allMedia.isNotEmpty()) {
                val accessibleIds = allMedia.mapTo(HashSet(allMedia.size)) { it.id }
                val orphanIds = statusSnapshot.keys.filterNot { it in accessibleIds }
                orphanIds.chunked(500).forEach {
                    semanticDao.deleteStatusesForMediaIds(it)
                    semanticDao.deleteEmbeddingsForMediaIds(it)
                }
                if (orphanIds.isNotEmpty()) meanDirty = true
            }

            val pendingMedia = allMedia.filter { media ->
                val status = statusSnapshot[media.id]
                val revision = contentRevision(media)
                when {
                    status == null -> true
                    status.statusState == SemanticProcessingStatusEntity.STATUS_COMPLETED && revision.isNotEmpty() && status.contentRevision != revision -> true

                    status.statusState == SemanticProcessingStatusEntity.STATUS_RETRYABLE -> true
                    else -> false
                }
            }
            val baseProfile = mlCpuController.currentProfile()
            val profile = if (sliceBudgetMs > 0L) {
                baseProfile.copy(maxSliceDurationMs = sliceBudgetMs)
            } else {
                baseProfile
            }
            val runnableMedia = runnableFor(profile, pendingMedia)
            val sliceStartMs = SystemClock.elapsedRealtime()
            val startGeneration = settings.semanticGeneration
            total = allMedia.size

            var processedCount = allMedia.count { media ->
                statusSnapshot[media.id]?.statusState == SemanticProcessingStatusEntity.STATUS_COMPLETED
            }
            registry.begin(
                pipeline = IndexingPipeline.SMART_SEARCH, total = total, processed = processedCount
            )

            if (meanDirty) {
                refreshMeanSafely()
            }

            if (pendingMedia.isEmpty()) {
                registry.complete(IndexingPipeline.SMART_SEARCH, total)
                return finish(RunnerOutcome.SUCCESS)
            }

            if (runnableMedia.isEmpty()) {
                registry.waitForNextRun(
                    IndexingPipeline.SMART_SEARCH,
                    processedCount,
                    total,
                    "Videos wait for an idle phone."
                )
                return finish(RunnerOutcome.SUCCESS)
            }

            var gatePaused = false
            var sliceExpired = false

            for (chunk in runnableMedia.chunked(profile.batchSize)) {
                currentCoroutineContext().ensureActive()
                if (isStale(startGeneration)) {
                    kind = IndexingOutcome.CANCELLED
                    note = "Index was reset"
                    return finish(RunnerOutcome.SUCCESS)
                }
                if (isSliceExpired(sliceStartMs, profile)) {
                    sliceExpired = true
                    break
                }

                val embeddings = mutableListOf<SemanticEmbeddingEntity>()
                val statuses = mutableListOf<SemanticProcessingStatusEntity>()
                val batchMediaIds = mutableListOf<Long>()

                for (media in chunk) {
                    currentCoroutineContext().ensureActive()
                    if (isSliceExpired(sliceStartMs, profile)) {
                        sliceExpired = true
                        break
                    }
                    if (shouldPause(profile)) {
                        gatePaused = true
                        break
                    }

                    val outcome = processSingleMedia(media, profile, sliceStartMs)
                    when (outcome) {

                        is ItemOutcome.Done -> {
                            val result = outcome.result
                            if (result.deletesExisting) batchMediaIds.add(media.id)
                            embeddings.addAll(result.embeddings)
                            statuses.add(result.status)
                            processedCount++
                            processedThisRun++
                            registry.report(
                                pipeline = IndexingPipeline.SMART_SEARCH,
                                processed = processedCount,
                                total = total,
                                currentItem = media.name
                            )
                        }

                        ItemOutcome.Interrupted -> {
                            if (isSliceExpired(sliceStartMs, profile)) sliceExpired = true
                            else gatePaused = true
                            break
                        }

                        ItemOutcome.Failed -> {
                            val attempts = (statusSnapshot[media.id]?.attemptCount ?: 0) + 1
                            val state = if (attempts >= MAX_ITEM_ATTEMPTS) {
                                SemanticProcessingStatusEntity.STATUS_PERMANENT_FAIL
                            } else {
                                SemanticProcessingStatusEntity.STATUS_RETRYABLE
                            }
                            statuses.add(
                                SemanticProcessingStatusEntity(
                                    mediaId = media.id,
                                    modelVersion = SemanticModelConfig.MODEL_VERSION,
                                    keyframeCount = 0,
                                    processedAt = System.currentTimeMillis(),
                                    contentRevision = contentRevision(media),
                                    statusState = state,
                                    attemptCount = attempts
                                )
                            )
                        }
                    }

                    if (isSliceExpired(sliceStartMs, profile)) {
                        sliceExpired = true
                        break
                    }
                    if (shouldPause(profile)) {
                        gatePaused = true
                        break
                    }
                    if (outcome is ItemOutcome.Done) {
                        mlCpuController.paceAfterItem(profile)
                    }

                }

                if (batchMediaIds.isNotEmpty() || statuses.isNotEmpty()) {
                    if (isStale(startGeneration)) {
                        kind = IndexingOutcome.CANCELLED
                        note = "Index was reset"
                        return finish(RunnerOutcome.SUCCESS)
                    }
                    semanticDao.commitProcessedBatch(batchMediaIds, embeddings, statuses)
                }

                registry.report(
                    pipeline = IndexingPipeline.SMART_SEARCH,
                    processed = processedCount,
                    total = total,
                    currentItem = null
                )
                onProgressNotification(
                    "Indexed $processedCount of $total items", processedCount, total
                )
                if (gatePaused || sliceExpired) break
            }

            if (processedThisRun > 0) {
                refreshMeanSafely()
            }

            if (gatePaused) {
                kind = IndexingOutcome.PARTIAL
                note = "Phone was busy"
                registry.waitForNextRun(
                    IndexingPipeline.SMART_SEARCH,
                    processedCount,
                    total,
                    "Will continue when your phone is free"
                )
                return finish(RunnerOutcome.RETRY)
            }

            if (sliceExpired) {
                kind = IndexingOutcome.PARTIAL
                note = "Time slice ended"
                registry.waitForNextRun(
                    IndexingPipeline.SMART_SEARCH,
                    processedCount,
                    total,
                    "Will continue in the next quiet run"
                )
                return finish(RunnerOutcome.SUCCESS)
            }

            if (processedCount >= total) {
                registry.complete(IndexingPipeline.SMART_SEARCH, total)
            } else {
                registry.waitForNextRun(
                    IndexingPipeline.SMART_SEARCH,
                    processedCount,
                    total,
                    if (profile.mode == MlCpuMode.ACTIVE) "Videos wait for an idle phone"
                    else "Some items could not be read"
                )
            }
            return finish(RunnerOutcome.SUCCESS)

        } catch (e: CancellationException) {
            Log.i(TAG, "Semantic runner cancelled")
            kind = IndexingOutcome.CANCELLED
            note = "Stopped"
            withContext(NonCancellable) { finish(RunnerOutcome.SUCCESS) }
            throw e
        } catch (e: OutOfMemoryError) {
            System.gc()
            Log.e(TAG, "OOM during semantic indexing", e)
            kind = IndexingOutcome.FAILED
            note = "Ran out of memory"
            registry.fail(
                IndexingPipeline.SMART_SEARCH, "Ran out of memory. It will try again later."
            )
            return finish(RunnerOutcome.FAILURE)
        } catch (e: Exception) {
            Log.e(TAG, "Semantic indexing failed on attempt $runAttemptCount", e)
            kind = IndexingOutcome.FAILED
            note = e.message ?: "Indexing stopped unexpectedly"
            return if (runAttemptCount >= MAX_ATTEMPTS - 1) {
                registry.fail(
                    IndexingPipeline.SMART_SEARCH, e.message ?: "Indexing stopped unexpectedly."
                )
                finish(RunnerOutcome.FAILURE)
            } else {
                finish(RunnerOutcome.RETRY)
            }
        } finally {
            withContext(NonCancellable) { semanticEmbedder.close() }
        }
    }

    private suspend fun processSingleMedia(
        media: MediaAsset, profile: MlCpuProfile, sliceStartMs: Long
    ): ItemOutcome {
        if (media.isVideo) {
            val storedTimestamps =
                semanticDao.getEmbeddingTimestamps(media.id, SemanticModelConfig.MODEL_VERSION)
                    .toSet()
            if (storedTimestamps.isEmpty()) {
                semanticDao.deleteEmbeddingsForMediaIds(listOf(media.id))
            }
            val resumeAfterMs = storedTimestamps.maxOrNull() ?: -1L
            var produced = 0
            var interrupted = false

            videoKeyframeExtractor.forEachKeyframe(
                uriString = media.uriString, resumeAfterMs = resumeAfterMs
            ) { timestampMs, bitmap ->
                currentCoroutineContext().ensureActive()
                if (isSliceExpired(sliceStartMs, profile) || shouldPause(profile)) {
                    interrupted = true
                    return@forEachKeyframe false
                }
                val vector = semanticEmbedder.embedBitmap(bitmap)
                if (vector != null) {
                    semanticDao.upsertEmbeddings(
                        listOf(
                            SemanticEmbeddingEntity(
                                mediaId = media.id,
                                timestampMs = timestampMs,
                                embeddingFp16 = SemanticVectorCodec.toByteArray(vector),
                                modelVersion = SemanticModelConfig.MODEL_VERSION,
                                processedAt = System.currentTimeMillis()
                            )
                        )
                    )
                    produced++
                }
                mlCpuController.paceAfterVideoFrame(profile)
                true
            }
            if (interrupted) return ItemOutcome.Interrupted
            val stored = storedTimestamps.size + produced
            if (stored == 0) return ItemOutcome.Failed

            return ItemOutcome.Done(
                SemanticItemResult(
                    embeddings = emptyList(),
                    deletesExisting = false,
                    status = SemanticProcessingStatusEntity(
                        mediaId = media.id,
                        modelVersion = SemanticModelConfig.MODEL_VERSION,
                        keyframeCount = stored,
                        processedAt = System.currentTimeMillis(),
                        contentRevision = contentRevision(media),
                        statusState = SemanticProcessingStatusEntity.STATUS_COMPLETED,
                        attemptCount = 0,

                        )
                )
            )
        }

        val bitmap = mlCpuController.runOnMlThread {
            BitmapLoader.loadBitmapBlocking(
                contentResolver = contentResolver,
                uriString = media.uriString,
                maxDimension = IMAGE_MAX_EDGE_PX
            )
        } ?: return ItemOutcome.Failed

        return try {
            val vector = semanticEmbedder.embedBitmap(bitmap) ?: return ItemOutcome.Failed

            ItemOutcome.Done(
                SemanticItemResult(
                    embeddings = listOf(
                        SemanticEmbeddingEntity(
                            mediaId = media.id,
                            timestampMs = 0L,
                            embeddingFp16 = SemanticVectorCodec.toByteArray(vector),
                            modelVersion = SemanticModelConfig.MODEL_VERSION,
                            processedAt = System.currentTimeMillis()
                        )
                    ), status = SemanticProcessingStatusEntity(
                        mediaId = media.id,
                        modelVersion = SemanticModelConfig.MODEL_VERSION,
                        keyframeCount = 1,
                        processedAt = System.currentTimeMillis(),
                        contentRevision = contentRevision(media),
                        statusState = SemanticProcessingStatusEntity.STATUS_COMPLETED,
                        attemptCount = 0,
                    )
                )
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun shouldPause(profile: MlCpuProfile): Boolean = when (profile.mode) {
        MlCpuMode.SUPER_BOOST -> false
        MlCpuMode.IDLE -> mlCpuController.isScreenOn() || gate.shouldPauseBackgroundWork()
        MlCpuMode.ACTIVE -> gate.shouldPauseBackgroundWork()
    }

    private fun runnableFor(profile: MlCpuProfile, pending: List<MediaAsset>): List<MediaAsset> =
        if (profile.mode == MlCpuMode.ACTIVE) pending.filterNot { it.isVideo } else pending


    private suspend fun isStale(startGeneration: Long): Boolean =
        settingsRepository.settings.first().semanticGeneration != startGeneration

    private suspend fun refreshMeanSafely() {
        runCatching { withContext(NonCancellable) { semanticVectorStore.refreshMean() } }
            .onFailure { Log.w(TAG, "Could not refresh mean vector", it) }
    }

    private fun isSliceExpired(startMs: Long, profile: MlCpuProfile): Boolean =
        profile.maxSliceDurationMs > 0L && (SystemClock.elapsedRealtime() - startMs) >= profile.maxSliceDurationMs

    private fun contentRevision(media: MediaAsset): String =
        media.thumbnailCacheKey ?: "${media.dateAdded}_${media.size}_${media.mimeType}"


    private companion object {
        const val TAG = "SemanticIndexingRunner"
        const val IMAGE_MAX_EDGE_PX = 512
        const val MAX_ATTEMPTS = 3
        const val MAX_ITEM_ATTEMPTS = 3

    }
}