package com.myurrrjj.chronicle.core.ml

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Log
import androidx.core.graphics.scale
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

@Singleton
class VideoKeyframeExtractor @Inject constructor(
    @ApplicationContext private val context: Context
) {

    suspend fun forEachKeyframe(
        uriString: String,
        maxEdgePx: Int = MAX_EDGE_PX,
        onFrame: suspend (timestampMs: Long, bitmap: Bitmap) -> Boolean
    ) = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uriString.toUri())
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L } ?: return@withContext
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0

            for (timestampMs in keyframeTimestamps(durationMs)) {
                currentCoroutineContext().ensureActive()
                val frame = loadFrame(retriever, timestampMs, width, height, maxEdgePx) ?: continue
                val keepGoing = try {
                    onFrame(timestampMs, frame)
                } finally {
                    frame.recycle()
                }
                if (!keepGoing) break
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not extract keyframes", e)
        } finally {
            runCatching { retriever.release() }
        }
    }

//    fun extractKeyframes(
//        uriString: String, maxEdgePx: Int = MAX_EDGE_PX
//    ): Flow<Pair<Long, Bitmap>> = flow {
//        val retriever = MediaMetadataRetriever()
//        var current: Bitmap? = null
//
//        try {
//            retriever.setDataSource(context, uriString.toUri())
//
//            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
//                ?.toLongOrNull()?.takeIf { it > 0L } ?: return@flow
//
//            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
//                ?.toIntOrNull() ?: 0
//            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
//                ?.toIntOrNull() ?: 0
//
//            for (timestampMs in keyframeTimestamps(durationMs)) {
//                currentCoroutineContext().ensureActive()
//                val frame = loadFrame(retriever, timestampMs, width, height, maxEdgePx) ?: continue
//                current = frame
//                emit(timestampMs to frame)
//                current = null
//                frame.recycle()
//            }
//        } catch (e: CancellationException) {
//            throw e
//        } catch (e: Exception) {
//            Log.w(TAG, "Could not extract keyframes", e)
//        } finally {
//            current?.recycle()
//            runCatching { retriever.release() }
//        }
//    }.flowOn(Dispatchers.IO)

    private fun keyframeTimestamps(durationMs: Long): List<Long> {
        val count =
            ceil(durationMs.toDouble() / KEYFRAME_INTERVAL_MS).toInt().coerceIn(1, MAX_KEYFRAMES)
        return (0 until count).map { index -> durationMs * index / count }
    }

    private fun loadFrame(
        retriever: MediaMetadataRetriever,
        timestampMs: Long,
        width: Int,
        height: Int,
        maxEdgePx: Int
    ): Bitmap? {
        val timeUs = timestampMs * 1000L
        val longestEdge = max(width, height)

        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && longestEdge > 0) {
            val scale =
                if (longestEdge > maxEdgePx) maxEdgePx.toFloat() / longestEdge.toFloat() else 1f
            val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
            val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
            retriever.getScaledFrameAtTime(
                timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetWidth, targetHeight
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } ?: return null

        if (max(frame.width, frame.height) <= maxEdgePx) return frame

        val scale = maxEdgePx.toFloat() / max(frame.width, frame.height).toFloat()
        val scaled = frame.scale(
            (frame.width * scale).roundToInt().coerceAtLeast(1),
            (frame.height * scale).roundToInt().coerceAtLeast(1)
        )
        if (scaled !== frame) frame.recycle()
        return scaled
    }

    companion object {
        const val KEYFRAME_SCHEMA_VERSION = 2
        private const val TAG = "VideoKeyframeExtractor"
        private const val KEYFRAME_INTERVAL_MS = 5_000L
        private const val MAX_KEYFRAMES = 120
        private const val MAX_EDGE_PX = 512
    }
}
