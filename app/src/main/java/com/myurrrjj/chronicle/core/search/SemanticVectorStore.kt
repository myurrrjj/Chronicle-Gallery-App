package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.data.local.projection.SemanticVectorRow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

data class SemanticHit(
    val mediaId: Long, val bestTimestampMs: Long, val score: Float
)

@Singleton
class SemanticVectorStore @Inject constructor(
    private val semanticDao: SemanticDao,
    private val meanFile: File
) {

    @Volatile
    private var cachedMean: FloatArray? = null

    suspend fun search(
        queryVector: FloatArray,
        eligibleMediaIds: Set<Long>? = null,
        topK: Int = SemanticMatchPolicy.TOP_K,
        minScore: Float = SemanticMatchPolicy.MIN_SCORE,
        relativeGuard: Boolean = true
    ): List<SemanticHit> {
        if (eligibleMediaIds != null && eligibleMediaIds.isEmpty()) return emptyList()
        val mean = loadMean()
        val centered = mean?.let { prepareCentered(queryVector, it) }
        val best = HashMap<Long, SemanticHit>()
        if (eligibleMediaIds != null && eligibleMediaIds.size <= TARGETED_ELIGIBLE_LIMIT) {
            for (chunk in eligibleMediaIds.chunked(IN_CHUNK_SIZE)) {
                currentCoroutineContext().ensureActive()
                val rows = semanticDao.getVectorRowsForMediaIds(MODEL_VERSION, chunk)
                for (row in rows) consider(row, queryVector, mean, centered, minScore, best)
            }
        } else {
            var lastMediaId = Long.MIN_VALUE
            var lastTimestampMs = Long.MIN_VALUE
            while (true) {
                currentCoroutineContext().ensureActive()
                val page = semanticDao.getVectorPage(
                    modelVersion = MODEL_VERSION,
                    lastMediaId = lastMediaId,
                    lastTimestampMs = lastTimestampMs,
                    pageSize = PAGE_SIZE
                )
                if (page.isEmpty()) break

                for (row in page) {
                    if (eligibleMediaIds != null && row.mediaId !in eligibleMediaIds) continue
                    consider(row, queryVector, mean, centered, minScore, best)
                }

                val last = page.last()
                lastMediaId = last.mediaId
                lastTimestampMs = last.timestampMs
                if (page.size < PAGE_SIZE) break
            }
        }

        return SemanticMatchPolicy.select(
            candidates = best.values.toList(),
            minScore = minScore,
            topK = topK,
            relativeGuard = relativeGuard
        )
    }

    suspend fun refreshMean() {
        val sum = DoubleArray(DIMENSIONS)
        var count = 0
        var lastMediaId = Long.MIN_VALUE
        var lastTimestampMs = Long.MIN_VALUE
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = semanticDao.getVectorPage(
                modelVersion = MODEL_VERSION,
                lastMediaId = lastMediaId,
                lastTimestampMs = lastTimestampMs,
                pageSize = PAGE_SIZE
            )
            if (page.isEmpty()) break

            for (row in page) {
                val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16) ?: continue
                for (index in 0 until DIMENSIONS) sum[index] += vector[index].toDouble()
                count++
            }

            val last = page.last()
            lastMediaId = last.mediaId
            lastTimestampMs = last.timestampMs
            if (page.size < PAGE_SIZE) break
        }

        if (count < 2) {
            clear()
            return
        }
        saveMean(FloatArray(DIMENSIONS) { (sum[it] / count).toFloat() }, count)
    }

    @Synchronized
    fun clear() {
        cachedMean = null
        meanFile.delete()
    }

    @Synchronized
    private fun loadMean(): FloatArray? {
        cachedMean?.let { return it }
        if (!meanFile.exists()) return null
        val bytes = runCatching { meanFile.readBytes() }.getOrNull() ?: return null
        if (bytes.size != MEAN_FILE_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = buffer.int
        val version = buffer.int
        if (count < 2 || version != MODEL_VERSION) return null
        val mean = FloatArray(DIMENSIONS) { buffer.float }
        cachedMean = mean
        return mean
    }

    @Synchronized
    private fun saveMean(mean: FloatArray, count: Int) {
        val buffer = ByteBuffer.allocate(MEAN_FILE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(count)
        buffer.putInt(MODEL_VERSION)
        for (value in mean) buffer.putFloat(value)
        val temp = File(meanFile.parentFile, meanFile.name + ".tmp")
        val saved = runCatching {
            temp.parentFile?.mkdirs()
            temp.writeBytes(buffer.array())
            Files.move(
                temp.toPath(),
                meanFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        }.isSuccess
        if (saved) {
            cachedMean = mean
        } else {
            temp.delete()
        }
    }

    private fun prepareCentered(queryVector: FloatArray, mean: FloatArray): CenteredQuery? {
        var dotQueryMean = 0f
        var normMeanSquared = 0f
        var normQueryCenteredSquared = 0f
        for (index in queryVector.indices) {
            val query = queryVector[index]
            val meanValue = mean[index]
            dotQueryMean += query * meanValue
            normMeanSquared += meanValue * meanValue
            val delta = query - meanValue
            normQueryCenteredSquared += delta * delta
        }
        if (normQueryCenteredSquared <= 1e-12f) return null
        return CenteredQuery(
            dotQueryMean = dotQueryMean,
            normMeanSquared = normMeanSquared,
            normQueryCentered = sqrt(normQueryCenteredSquared)
        )
    }

    private fun consider(
        row: SemanticVectorRow,
        queryVector: FloatArray,
        mean: FloatArray?,
        centered: CenteredQuery?,
        minScore: Float,
        best: MutableMap<Long, SemanticHit>
    ) {
        val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16) ?: return
        val score =
            if (mean != null && centered != null) {
                centeredCosine(queryVector, vector, mean, centered)
            } else {
                SemanticVectorCodec.dotProduct(queryVector, vector)
            }
        if (!score.isFinite() || score < minScore) return

        val current = best[row.mediaId]
        if (current == null || score > current.score || (score == current.score && row.timestampMs < current.bestTimestampMs)) {
            best[row.mediaId] = SemanticHit(row.mediaId, row.timestampMs, score)
        }
    }

    private fun centeredCosine(
        queryVector: FloatArray,
        vector: FloatArray,
        mean: FloatArray,
        centered: CenteredQuery
    ): Float {
        var dotQueryVector = 0f
        var dotVectorMean = 0f
        var normVectorSquared = 0f
        for (index in vector.indices) {
            val value = vector[index]
            dotQueryVector += queryVector[index] * value
            dotVectorMean += value * mean[index]
            normVectorSquared += value * value
        }
        val numerator =
            dotQueryVector - centered.dotQueryMean - dotVectorMean + centered.normMeanSquared
        val radicand = normVectorSquared - 2f * dotVectorMean + centered.normMeanSquared
        if (radicand <= 0f) return 0f
        val denominator = centered.normQueryCentered * sqrt(radicand)
        if (denominator <= 1e-6f) return 0f
        return numerator / denominator
    }

    private class CenteredQuery(
        val dotQueryMean: Float,
        val normMeanSquared: Float,
        val normQueryCentered: Float
    )

    private companion object {
        const val MODEL_VERSION = SemanticModelConfig.MODEL_VERSION
        const val DIMENSIONS = SemanticModelConfig.EMBEDDING_DIM
        const val PAGE_SIZE = 128
        const val TARGETED_ELIGIBLE_LIMIT = 500
        const val IN_CHUNK_SIZE = 500
        const val MEAN_HEADER_BYTES = 8
        const val MEAN_FILE_BYTES = MEAN_HEADER_BYTES + DIMENSIONS * Float.SIZE_BYTES
    }
}
