package com.myurrrjj.chronicle.core.work.runner

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.myurrrjj.chronicle.core.ml.FaceClusterer
import com.myurrrjj.chronicle.core.ml.FaceCropper
import com.myurrrjj.chronicle.core.ml.FaceEmbedder
import com.myurrrjj.chronicle.core.ml.MlKitFaceDetector
import com.myurrrjj.chronicle.core.util.BitmapLoader
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.data.local.dao.FaceDao
import com.myurrrjj.chronicle.data.local.entity.FaceEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.MediaProcessingStatusEntity
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FaceIndexingRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val faceDao: FaceDao,
    private val faceDetector: MlKitFaceDetector,
    private val faceEmbedder: FaceEmbedder,
    private val faceClusterer: FaceClusterer,
    private val registry: BackgroundTaskRegistry,
    private val gate: MlExecutionGate,
    private val contentResolver: ContentResolver
) {
    suspend fun run(
        runAttemptCount: Int,
        onProgressNotification: suspend (text: String, processed: Int, total: Int) -> Unit
    ): RunnerOutcome {
        try {
            onProgressNotification("Preparing your photos…", 0, 0)

            if (isPauseRequested()) {
                registry.confirmFacePaused(0, 0)
                return RunnerOutcome.SUCCESS
            }

            faceClusterer.reclusterOrphans()

            val allImages = mediaRepository.getAllMedia().first().filter { !it.isVideo }
            val alreadyProcessedIds = faceDao.getProcessedMediaIds().toSet()
            val pendingMedia = allImages.filter { it.id !in alreadyProcessedIds }

            val totalLibrary = allImages.size
            var processedCount = totalLibrary - pendingMedia.size
            var facesCount = faceDao.getFaceCount()

            registry.beginFace(
                total = totalLibrary, processed = processedCount, facesFound = facesCount
            )

            if (pendingMedia.isEmpty()) {
                registry.completeFace(totalLibrary)
                return RunnerOutcome.SUCCESS
            }

            val cropDir = File(context.filesDir, CROP_DIR).apply { mkdirs() }
            var pausedOut = false
            var thermalPaused = false

            for (chunk in pendingMedia.chunked(BATCH_SIZE)) {
                currentCoroutineContext().ensureActive()

                if (gate.isThermallyThrottled.value) {
                    thermalPaused = true
                    break
                }

                if (isPauseRequested()) {
                    yield()
                    if (isPauseRequested()) {
                        pausedOut = true
                        break
                    }
                }

                val batchEmbeddings = mutableListOf<Pair<FaceEmbeddingEntity, Bitmap>>()
                val ledger = mutableListOf<MediaProcessingStatusEntity>()

                for (media in chunk) {
                    currentCoroutineContext().ensureActive()

                    val facesForMedia = processSingleMedia(media)
                    batchEmbeddings.addAll(facesForMedia)

                    ledger.add(
                        MediaProcessingStatusEntity(
                            mediaId = media.id, facesFound = facesForMedia.size
                        )
                    )

                    processedCount++

                    registry.reportFace(
                        processed = processedCount,
                        total = totalLibrary,
                        facesFound = facesCount + batchEmbeddings.size,
                        currentItem = media.name
                    )
                }

                batchEmbeddings.forEach { (entity, bitmap) ->
                    writeCrop(cropDir, entity.mediaId, entity.faceIndex, bitmap)
                }

                chunk.forEach { media ->
                    val faceCount = batchEmbeddings.count { it.first.mediaId == media.id }
                    pruneExtraCrops(cropDir, media.id, faceCount)
                }

                val savedEntities = try {
                    val insertedIds = faceDao.commitProcessedBatch(
                        mediaIds = chunk.map { it.id },
                        embeddings = batchEmbeddings.map { it.first },
                        statuses = ledger
                    )
                    batchEmbeddings.mapIndexed { index, pair ->
                        pair.first.copy(embeddingId = insertedIds[index])
                    }
                } finally {
                    batchEmbeddings.forEach { it.second.recycle() }
                }

                currentCoroutineContext().ensureActive()
                faceClusterer.clusterEmbeddings(savedEntities)

                facesCount = faceDao.getFaceCount()

                registry.reportFace(
                    processed = processedCount,
                    total = totalLibrary,
                    facesFound = facesCount,
                    currentItem = null
                )

                onProgressNotification(
                    "Indexed $processedCount of $totalLibrary photos", processedCount, totalLibrary
                )
            }

            if (thermalPaused) {
                registry.confirmFacePaused(
                    processed = processedCount,
                    total = totalLibrary,
                    message = "Paused while device cools down"
                )
                return RunnerOutcome.RETRY
            }

            if (pausedOut) {
                registry.confirmFacePaused(processedCount, totalLibrary)
            } else {
                registry.completeFace(totalLibrary)
            }
            return RunnerOutcome.SUCCESS

        } catch (e: CancellationException) {
            Log.i(TAG, "Face runner cancelled")
            throw e
        } catch (e: OutOfMemoryError) {
            System.gc()
            Log.e(TAG, "OOM during face indexing", e)
            registry.failFace("Ran out of memory. Resume to continue from here.")
            return RunnerOutcome.FAILURE
        } catch (e: Exception) {
            Log.e(TAG, "Face indexing failed on attempt $runAttemptCount", e)
            return if (runAttemptCount >= MAX_ATTEMPTS - 1) {
                registry.failFace(e.message ?: "Indexing stopped unexpectedly.")
                RunnerOutcome.FAILURE
            } else {
                RunnerOutcome.RETRY
            }
        }
    }

    private suspend fun isPauseRequested(): Boolean = runCatching {
        settingsRepository.settings.first().faceIndexingPaused
    }.getOrDefault(false)

    private fun writeCrop(
        cropDir: File, mediaId: Long, faceIndex: Int, bitmap: Bitmap
    ) {
        val file = File(cropDir, "${mediaId}_${faceIndex}.jpg")

        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not write crop for media $mediaId face $faceIndex", e)
        }
    }

    private fun pruneExtraCrops(
        cropDir: File, mediaId: Long, keepCount: Int
    ) {
        val prefix = "${mediaId}_"

        cropDir.listFiles { file -> file.name.startsWith(prefix) }?.forEach { file ->
            val index = file.name.removePrefix(prefix).removeSuffix(".jpg").toIntOrNull()

            if (index == null || index >= keepCount) {
                runCatching { file.delete() }
            }
        }
    }

    private suspend fun processSingleMedia(
        media: MediaAsset
    ): List<Pair<FaceEmbeddingEntity, Bitmap>> {
        val bitmap = BitmapLoader.loadBitmap(
            contentResolver = contentResolver,
            uriString = media.uriString,
            maxDimension = 1600
        ) ?: return emptyList()
        return try {
            val faces = faceDetector.detectFaces(bitmap)
            val results = mutableListOf<Pair<FaceEmbeddingEntity, Bitmap>>()

            for ((index, face) in faces.withIndex()) {
                currentCoroutineContext().ensureActive()

                val croppedFace = FaceCropper.cropFace(bitmap, face, margin = 0.2f) ?: continue

                try {
                    val preProcessed = FaceCropper.preprocessForEmbedding(croppedFace)

                    try {
                        val embeddingArray = faceEmbedder.generateEmbedding(preProcessed)

                        if (embeddingArray == null) {
                            croppedFace.recycle()
                            continue
                        }

                        val boundingBox = face.boundingBox

                        val entity = FaceEmbeddingEntity(
                            mediaId = media.id,
                            faceIndex = index,
                            embedding = embeddingArray,
                            boundsLeft = boundingBox.left.toFloat(),
                            boundsTop = boundingBox.top.toFloat(),
                            boundsRight = boundingBox.right.toFloat(),
                            boundsBottom = boundingBox.bottom.toFloat(),
                            processedAt = System.currentTimeMillis()
                        )

                        results.add(Pair(entity, croppedFace))
                    } finally {
                        if (preProcessed !== croppedFace) {
                            preProcessed.recycle()
                        }
                    }
                } catch (e: Exception) {
                    croppedFace.recycle()

                    if (e is kotlin.coroutines.cancellation.CancellationException) throw e

                    Log.e(TAG, "Error processing face in media ${media.id}", e)
                }
            }

            results
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "FaceIndexingRunner"
        private const val BATCH_SIZE = 20
        private const val MAX_ATTEMPTS = 3
        private const val CROP_DIR = "face_crops"
    }
}