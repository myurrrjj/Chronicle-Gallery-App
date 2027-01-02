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
import com.myurrrjj.chronicle.core.ml.MlCpuMode
import com.myurrrjj.chronicle.core.ml.MlCpuProfile
import com.myurrrjj.chronicle.core.ml.MlKitFaceDetector
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
import com.myurrrjj.chronicle.core.util.BitmapLoader
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.data.local.dao.FaceDao
import com.myurrrjj.chronicle.data.local.entity.FaceEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.MediaProcessingStatusEntity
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
    private val historyRepository: IndexingHistoryRepository

) {
    suspend fun run(
        runAttemptCount: Int, trigger: IndexingTrigger, sliceBudgetMs: Long = 0L,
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
                        pipeline = IndexingPipeline.PEOPLE,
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
            onProgressNotification("Preparing your library…", 0, 0)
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

            total = allMedia.size
            var processedCount = total - pendingMedia.size
            var facesCount = faceDao.getFaceCount()

            registry.begin(
                pipeline = IndexingPipeline.PEOPLE,
                total = total,
                processed = processedCount,
                facesFound = facesCount
            )

            if (pendingMedia.isEmpty()) {
                registry.complete(IndexingPipeline.PEOPLE, total)
                return finish(RunnerOutcome.SUCCESS)
            }

            val cropDir = File(context.filesDir, CROP_DIR).apply { mkdirs() }
            val baseProfile = mlCpuController.currentProfile()
            val profile = if (sliceBudgetMs > 0L) {
                baseProfile.copy(maxSliceDurationMs = sliceBudgetMs)
            } else {
                baseProfile
            }
            val runnableMedia = runnableFor(profile, pendingMedia)
            if (runnableMedia.isEmpty()) {
                registry.waitForNextRun(
                    IndexingPipeline.PEOPLE, processedCount, total, "Videos wait for an idle phone"
                )
                return finish(RunnerOutcome.SUCCESS)
            }

            val sliceStartMs = SystemClock.elapsedRealtime()
            var gatePaused = false
            var sliceExpired = false

            for (chunk in runnableMedia.chunked(profile.batchSize)) {
                currentCoroutineContext().ensureActive()

                val batchEmbeddings = mutableListOf<Pair<FaceEmbeddingEntity, Bitmap>>()
                val ledger = mutableListOf<MediaProcessingStatusEntity>()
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

                    val facesForMedia = processSingleMedia(media, profile, sliceStartMs)
                    if (facesForMedia == null) {
                        if (isSliceExpired(sliceStartMs, profile)) sliceExpired =
                            true else gatePaused = true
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
                    processedThisRun++

                    registry.report(
                        pipeline = IndexingPipeline.PEOPLE,
                        processed = processedCount,
                        total = total,
                        currentItem = media.name,
                        facesFound = facesCount + batchEmbeddings.size
                    )

                    mlCpuController.paceAfterItem(profile)
                }

                mlCpuController.runOnMlThread {
                    batchEmbeddings.forEach { (entity, bitmap) ->
                        writeCrop(cropDir, entity.mediaId, entity.faceIndex, bitmap)
                    }
                }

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

                registry.report(
                    pipeline = IndexingPipeline.PEOPLE,
                    processed = processedCount,
                    total = total,
                    currentItem = null,
                    facesFound = facesCount
                )

                onProgressNotification(
                    "Indexed $processedCount of $total photos", processedCount, total
                )

                if (gatePaused || sliceExpired) break
            }

            if (gatePaused) {
                kind = IndexingOutcome.PARTIAL
                note = "Phone was busy"
                registry.waitForNextRun(
                    IndexingPipeline.PEOPLE,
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
                    IndexingPipeline.PEOPLE,
                    processedCount,
                    total,
                    "Will continue in the next quiet run"
                )
                return finish(RunnerOutcome.SUCCESS)
            }

            if (processedCount >= total) {
                registry.complete(IndexingPipeline.PEOPLE, total)
            } else {
                registry.waitForNextRun(
                    IndexingPipeline.PEOPLE,
                    processedCount,
                    total,
                    if (profile.mode == MlCpuMode.ACTIVE) "Videos wait for an idle phone"
                    else "Some items could not be read"
                )
            }
            return finish(RunnerOutcome.SUCCESS)

        } catch (e: CancellationException) {
            Log.i(TAG, "Face runner cancelled")
            kind = IndexingOutcome.CANCELLED
            note = "Stopped"
            withContext(NonCancellable) { finish(RunnerOutcome.SUCCESS) }
            throw e
        } catch (e: OutOfMemoryError) {
            System.gc()
            Log.e(TAG, "OOM during face indexing", e)
            kind = IndexingOutcome.FAILED
            note = "Ran out of memory"
            registry.fail(IndexingPipeline.PEOPLE, "Ran out of memory. It will try again later.")
            return finish(RunnerOutcome.FAILURE)
        } catch (e: Exception) {
            Log.e(TAG, "Face indexing failed on attempt $runAttemptCount", e)
            kind = IndexingOutcome.FAILED
            note = e.message ?: "Indexing stopped unexpectedly"
            return if (runAttemptCount >= MAX_ATTEMPTS - 1) {
                registry.fail(
                    IndexingPipeline.PEOPLE, e.message ?: "Indexing stopped unexpectedly."
                )
                finish(RunnerOutcome.FAILURE)
            } else {
                finish(RunnerOutcome.RETRY)
            }
        }
    }

    private fun shouldPause(profile: MlCpuProfile): Boolean = when (profile.mode) {
        MlCpuMode.SUPER_BOOST -> false
        MlCpuMode.IDLE -> mlCpuController.isScreenOn() || gate.shouldPauseBackgroundWork()
        MlCpuMode.ACTIVE -> gate.shouldPauseBackgroundWork()
    }

    private fun runnableFor(profile: MlCpuProfile, pending: List<MediaAsset>): List<MediaAsset> =
        if (profile.mode == MlCpuMode.ACTIVE) pending.filterNot { it.isVideo } else pending

    private fun isSliceExpired(startMs: Long, profile: MlCpuProfile): Boolean =
        profile.maxSliceDurationMs > 0L && (SystemClock.elapsedRealtime() - startMs) >= profile.maxSliceDurationMs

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
                if (isSliceExpired(sliceStartMs, profile) || shouldPause(profile)) {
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
        private const val MAX_ATTEMPTS = 3
        private const val CROP_DIR = "face_crops"
        private const val VIDEO_FRAME_MAX_EDGE_PX = 1024
        private const val MAX_FACES_PER_VIDEO = 30
        private const val SAME_FACE_THRESHOLD = 0.7f
    }
}