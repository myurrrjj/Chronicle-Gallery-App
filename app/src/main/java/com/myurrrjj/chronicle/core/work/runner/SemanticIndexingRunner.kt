package com.myurrrjj.chronicle.core.work.runner

import android.content.ContentResolver
import android.content.Context
import android.util.Log
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
import com.myurrrjj.chronicle.core.util.BitmapLoader
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.data.local.entity.SemanticEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.SemanticProcessingStatusEntity
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.SemanticIndexingStatus
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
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
    private val contentResolver: ContentResolver

) {

    private data class SemanticItemResult(
        val embeddings: List<SemanticEmbeddingEntity>, val status: SemanticProcessingStatusEntity
    )

    suspend fun run(
        runAttemptCount: Int,
        onProgressNotification: suspend (text: String, processed: Int, total: Int) -> Unit
    ): RunnerOutcome {
        try {
            onProgressNotification("Preparing your library…", 0, 0)
            if (!SemanticModelConfig.isModelDownloaded(context)) {
                registry.setSemanticStatus(
                    SemanticIndexingStatus.PAUSED, "Download the Smart Search model first."
                )
                return RunnerOutcome.SUCCESS
            }
            if (isPauseRequested()) {
                registry.confirmSemanticPaused(0, 0)
                return RunnerOutcome.SUCCESS
            }

            val allMedia = mediaRepository.getAllMedia().first()
            val alreadyProcessedIds =
                semanticDao.getProcessedMediaIds(SemanticModelConfig.MODEL_VERSION).toSet()
            val pendingMedia = allMedia.filter { it.id !in alreadyProcessedIds }
            val profile = mlCpuController.currentProfile()
            val startGeneration = settingsRepository.settings.first().semanticGeneration
            val totalLibrary = allMedia.size

            var processedCount = totalLibrary - pendingMedia.size
            registry.beginSemantic(total = totalLibrary, processed = processedCount)
            if (pendingMedia.isEmpty()) {
                registry.completeSemantic(totalLibrary)
                return RunnerOutcome.SUCCESS
            }

            var pausedOut = false
            var gatePaused = false
            for (chunk in pendingMedia.chunked(profile.batchSize)) {
                currentCoroutineContext().ensureActive()
                if (isStale(startGeneration)) return RunnerOutcome.SUCCESS
                if (isPauseRequested()) {

                    yield()
                    if (isPauseRequested()) {
                        pausedOut = true
                        break
                    }
                }
                val embeddings = mutableListOf<SemanticEmbeddingEntity>()
                val statuses = mutableListOf<SemanticProcessingStatusEntity>()
                val batchMediaIds = mutableListOf<Long>()
                for (media in chunk) {
                    currentCoroutineContext().ensureActive()

                    if (gate.shouldPauseBackgroundWork()) {
                        gatePaused = true
                        break
                    }
                    val result = processSingleMedia(media) ?: continue
                    batchMediaIds.add(media.id)
                    embeddings.addAll(result.embeddings)
                    statuses.add(result.status)
                    processedCount++
                    registry.reportSemantic(
                        processed = processedCount, total = totalLibrary, currentItem = media.name
                    )
                }
                if (batchMediaIds.isNotEmpty()) {
                    if (isStale(startGeneration)) return RunnerOutcome.SUCCESS
                    semanticDao.commitProcessedBatch(batchMediaIds, embeddings, statuses)
                }

                registry.reportSemantic(
                    processed = processedCount, total = totalLibrary, currentItem = null
                )
                onProgressNotification(
                    "Indexed $processedCount of $totalLibrary items", processedCount, totalLibrary
                )
                if (gatePaused) break
            }
            if (gatePaused) {
                registry.confirmSemanticPaused(
                    processedCount, totalLibrary, "Paused while device is busy"
                )
                return RunnerOutcome.RETRY
            }
            if (pausedOut) {
                registry.confirmSemanticPaused(processedCount, totalLibrary)
                return RunnerOutcome.SUCCESS
            }
            if (processedCount >= totalLibrary) {
                registry.completeSemantic(totalLibrary)
            } else {
                registry.confirmSemanticPaused(
                    processedCount,
                    totalLibrary,
                    "Some items couldn't be indexed. Resume to try again."
                )
            }
            return RunnerOutcome.SUCCESS
        } catch (e: CancellationException) {
            Log.i(TAG, "Semantic runner cancelled")
            throw e
        } catch (e: OutOfMemoryError) {
            System.gc()
            Log.e(TAG, "OOM during semantic indexing", e)
            registry.failSemantic("Ran out of memory. Resume to continue from here.")
            return RunnerOutcome.FAILURE
        } catch (e: Exception) {
            Log.e(TAG, "Semantic indexing failed on attempt $runAttemptCount", e)
            return if (runAttemptCount >= MAX_ATTEMPTS - 1) {
                registry.failSemantic(e.message ?: "Indexing stopped unexpectedly.")
                RunnerOutcome.FAILURE
            } else {
                RunnerOutcome.RETRY
            }
        } finally {
            semanticEmbedder.close()
        }
    }

    private suspend fun processSingleMedia(media: MediaAsset): SemanticItemResult? {
        if (media.isVideo) {
            val embeddings = mutableListOf<SemanticEmbeddingEntity>()
            videoKeyframeExtractor.extractKeyframes(media.uriString)
                .collect { (timestampMs, bitmap) ->
                    val vector = semanticEmbedder.embedBitmap(bitmap) ?: return@collect
                    embeddings.add(
                        SemanticEmbeddingEntity(
                            mediaId = media.id,
                            timestampMs = timestampMs,
                            embeddingFp16 = SemanticVectorCodec.toByteArray(vector),
                            modelVersion = SemanticModelConfig.MODEL_VERSION,
                            processedAt = System.currentTimeMillis()
                        )
                    )
                }
            if (embeddings.isEmpty()) return null
            return SemanticItemResult(
                embeddings = embeddings, status = SemanticProcessingStatusEntity(
                    mediaId = media.id,
                    modelVersion = SemanticModelConfig.MODEL_VERSION,
                    keyframeCount = embeddings.size,
                    processedAt = System.currentTimeMillis()
                )
            )
        }
        val bitmap = BitmapLoader.loadBitmap(
            contentResolver = contentResolver,
            uriString = media.uriString,
            maxDimension = IMAGE_MAX_EDGE_PX
        ) ?: return null

        return try {
            val vector = semanticEmbedder.embedBitmap(bitmap) ?: return null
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
                    processedAt = System.currentTimeMillis()
                )
            )
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun isPauseRequested(): Boolean = runCatching {
        settingsRepository.settings.first().semanticIndexingPaused
    }.getOrDefault(false)

    private suspend fun isStale(startGeneration: Long): Boolean =
        settingsRepository.settings.first().semanticGeneration != startGeneration


    private companion object {
        const val TAG = "SemanticIndexingRunner"
        const val IMAGE_MAX_EDGE_PX = 512
        const val MAX_ATTEMPTS = 3
    }
}
