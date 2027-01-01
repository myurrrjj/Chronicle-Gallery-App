package com.myurrrjj.chronicle.core.work.runner

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.myurrrjj.chronicle.core.ml.FaceClusterer
import com.myurrrjj.chronicle.core.ml.FaceCropper
import com.myurrrjj.chronicle.core.ml.FaceEmbedder
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.ml.MlCpuProfile
import com.myurrrjj.chronicle.core.ml.MlKitFaceDetector
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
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
import kotlin.math.sqrt

@Singleton
class FaceIndexingRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val faceDao: FaceDao,
    private val faceDetector: MlKitFaceDetector,
    private val faceEmbedder: FaceEmbedder,
    private val faceClusterer: FaceClusterer,
    private val videoKeyframeExtractor: VideoKeyframeExtractor,
    private val registry: BackgroundTaskRegistry,
    private val gate: MlExecutionGate,
    private val contentResolver: ContentResolver,
    private val mlCpuController: MlCpuController,

    ) {
    suspend fun run(
        runAttemptCount: Int,
        onProgressNotification: suspend (text: String, processed: Int, total: Int) -> Unit
    ): RunnerOutcome {
        try {
            onProgressNotification("Preparing your library…", 0, 0)

            if (isPauseRequested()) {
                registry.confirmFacePaused(0, 0)
                return RunnerOutcome.SUCCESS
            }

            faceClusterer.reclusterOrphans()
            val allMedia = mediaRepository.getAllMedia().first()
            val alreadyProcessedIds = faceDao.getProcessedMediaIds().toMutableSet()
            val settings = settingsRepository.settings.first()
            if (settings.faceVideoKeyframeVersion < VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION) {
                val videoIds =
                    allMedia.filter { it.isVideo && it.id in alreadyProcessedIds }.map { it.id }
                videoIds.chunked(500).forEach { faceDao.deleteStatusesForMediaIds(it) }
                alreadyProcessedIds.removeAll(videoIds.toSet())
                settingsRepository.setFaceVideoKeyframeVersion(VideoKeyframeExtractor.KEYFRAME_SCHEMA_VERSION)
            }
            val pendingMedia = allMedia.filter { it.id !in alreadyProcessedIds }

            val totalLibrary = allMedia.size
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
            val profile = mlCpuController.currentProfile()
            val sliceStartMs = SystemClock.elapsedRealtime()
            var pausedOut = false
            var gatePaused = false
            var sliceExpired = false


            for (chunk in pendingMedia.chunked(profile.batchSize)) {
                currentCoroutineContext().ensureActive()
                if (gate.shouldPauseBackgroundWork()) {
                    gatePaused = true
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
                val batchMediaIds = mutableListOf<Long>()

                for (media in chunk) {
                    currentCoroutineContext().ensureActive()
                    if (isSliceExpired(sliceStartMs, profile)) {
                        sliceExpired = true
                        break

                    }
                    if (gate.shouldPauseBackgroundWork()) {
                        gatePaused = true
                        break
                    }
                    if (isPauseRequested()) {
                        pausedOut = true
                        break
                    }


                    val facesForMedia = processSingleMedia(media, profile, sliceStartMs)
                    if (facesForMedia == null) {
                        when {
                            isSliceExpired(sliceStartMs, profile) -> sliceExpired = true
                            isPauseRequested() -> pausedOut = true
                            else -> gatePaused = true
                        }
                        break
                    }

                    batchMediaIds.add(media.id)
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

                mlCpuController.paceAfterItem(profile)


                batchMediaIds.forEach { mediaId ->
                    val faceCount = batchEmbeddings.count { it.first.mediaId == mediaId }
                    pruneExtraCrops(cropDir, mediaId, faceCount)
                }


                val savedEntities = try {
                    val insertedIds = faceDao.commitProcessedBatch(
                        mediaIds = batchMediaIds,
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

            if (gatePaused) {
                registry.confirmFacePaused(
                    processed = processedCount,
                    total = totalLibrary,
                    message = "Paused while device is busy"
                )
                return RunnerOutcome.RETRY
            }

            if (pausedOut) {
                registry.confirmFacePaused(processedCount, totalLibrary)
                return RunnerOutcome.SUCCESS
            }
            if (sliceExpired) {
                registry.confirmFacePaused(
                    processedCount, totalLibrary, "Will continue in next quiet run"
                )
                return RunnerOutcome.SUCCESS
            }
            registry.completeFace(totalLibrary)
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
        media: MediaAsset, profile: MlCpuProfile, sliceStartMs: Long
    ): List<Pair<FaceEmbeddingEntity, Bitmap>>? {
        if (media.isVideo) return processVideo(media, profile, sliceStartMs)
        val bitmap = mlCpuController.runOnMlThread {
            BitmapLoader.loadBitmapBlocking(
                contentResolver = contentResolver, uriString = media.uriString, maxDimension = 1600
            )
        } ?: return emptyList()

        return try {
            val faces = faceDetector.detectFaces(bitmap)
            val results = mutableListOf<Pair<FaceEmbeddingEntity, Bitmap>>()

            for ((index, face) in faces.withIndex()) {
                currentCoroutineContext().ensureActive()

                val croppedFace = FaceCropper.cropFace(bitmap, face, margin = 0.2f) ?: continue

                try {
                    val embeddingArray = embedFace(croppedFace)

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

    private suspend fun processVideo(
        media: MediaAsset, profile: MlCpuProfile, sliceStartMs: Long
    ): List<Pair<FaceEmbeddingEntity, Bitmap>>? {
        val results = mutableListOf<Pair<FaceEmbeddingEntity, Bitmap>>()
        val accepted = mutableListOf<FloatArray>()
        var nextIndex = 0
        var interrupted = false


        try {
            videoKeyframeExtractor.forEachKeyframe(
                uriString = media.uriString, maxEdgePx = VIDEO_FRAME_MAX_EDGE_PX
            ) { timestampMs, bitmap ->
                if (results.size >= MAX_FACES_PER_VIDEO) return@forEachKeyframe false
                if (isSliceExpired(
                        sliceStartMs,
                        profile
                    ) || gate.shouldPauseBackgroundWork() || isPauseRequested()
                ) {
                    interrupted = true
                    return@forEachKeyframe false
                }

                val faces = faceDetector.detectFaces(bitmap)

                for (face in faces) {
                    currentCoroutineContext().ensureActive()
                    if (results.size >= MAX_FACES_PER_VIDEO) break

                    val croppedFace = FaceCropper.cropFace(bitmap, face, margin = 0.2f) ?: continue

                    try {
                        val embeddingArray = embedFace(croppedFace)

                        if (embeddingArray == null) {
                            croppedFace.recycle()
                            continue
                        }

                        if (accepted.any { isSameFace(it, embeddingArray) }) {
                            croppedFace.recycle()
                            continue
                        }

                        accepted.add(embeddingArray)

                        val boundingBox = face.boundingBox

                        results.add(
                            FaceEmbeddingEntity(
                                mediaId = media.id,
                                faceIndex = nextIndex,
                                embedding = embeddingArray,
                                boundsLeft = boundingBox.left.toFloat(),
                                boundsTop = boundingBox.top.toFloat(),
                                boundsRight = boundingBox.right.toFloat(),
                                boundsBottom = boundingBox.bottom.toFloat(),
                                processedAt = System.currentTimeMillis(),
                                timestampMs = timestampMs
                            ) to croppedFace
                        )
                        nextIndex++
                    } catch (e: Exception) {
                        croppedFace.recycle()
                        if (e is kotlin.coroutines.cancellation.CancellationException) throw e
                        Log.e(TAG, "Error processing face in video ${media.id}", e)
                    }
                }
                mlCpuController.paceAfterVideoFrame(profile)
                results.size < MAX_FACES_PER_VIDEO
            }
        } catch (e: CancellationException) {
            results.forEach { it.second.recycle() }
            throw e
        }

        if (interrupted) {
            results.forEach { it.second.recycle() }
            return null
        }
        return results
    }

    private fun isSliceExpired(startMs: Long, profile: MlCpuProfile): Boolean =
        profile.maxSliceDurationMs > 0L && (SystemClock.elapsedRealtime() - startMs) >= profile.maxSliceDurationMs


    private suspend fun embedFace(croppedFace: Bitmap): FloatArray? {
        val preProcessed = FaceCropper.preprocessForEmbedding(croppedFace)
        return try {
            faceEmbedder.generateEmbedding(preProcessed)
        } finally {
            if (preProcessed !== croppedFace) {
                preProcessed.recycle()
            }
        }
    }

    private fun isSameFace(a: FloatArray, b: FloatArray): Boolean {
        if (a.size != b.size) return false

        var dot = 0f
        var normA = 0f
        var normB = 0f

        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }

        val denominator = sqrt(normA) * sqrt(normB)
        return denominator > 0f && dot / denominator >= SAME_FACE_THRESHOLD
    }

    companion object {
        private const val TAG = "FaceIndexingRunner"
        private const val BATCH_SIZE = 20
        private const val MAX_ATTEMPTS = 3
        private const val CROP_DIR = "face_crops"
        private const val VIDEO_FRAME_MAX_EDGE_PX = 1024
        private const val MAX_FACES_PER_VIDEO = 30
        private const val SAME_FACE_THRESHOLD = 0.7f
    }
}