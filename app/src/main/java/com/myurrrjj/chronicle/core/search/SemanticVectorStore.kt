package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.data.local.projection.SemanticVectorRow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject
import javax.inject.Singleton

data class SemanticHit(
    val mediaId: Long, val bestTimestampMs: Long, val score: Float
)

@Singleton
class SemanticVectorStore @Inject constructor(
    private val semanticDao: SemanticDao
) {

    suspend fun search(
        queryVector: FloatArray,
        eligibleMediaIds: Set<Long>? = null,
        topK: Int = SemanticMatchPolicy.TOP_K,
        minScore: Float = SemanticMatchPolicy.MIN_SCORE,
        relativeGuard: Boolean = true
    ): List<SemanticHit> {
        if (eligibleMediaIds != null && eligibleMediaIds.isEmpty()) return emptyList()
        val best = HashMap<Long, SemanticHit>()
        if (eligibleMediaIds != null && eligibleMediaIds.size <= TARGETED_ELIGIBLE_LIMIT) {
            for (chunk in eligibleMediaIds.chunked(IN_CHUNK_SIZE)) {
                currentCoroutineContext().ensureActive()
                val rows = semanticDao.getVectorRowsForMediaIds(MODEL_VERSION, chunk)
                for (row in rows) consider(row, queryVector, minScore, best)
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
                    consider(row, queryVector, minScore, best)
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

    fun clear() = Unit

    private fun consider(
        row: SemanticVectorRow,
        queryVector: FloatArray,
        minScore: Float,
        best: MutableMap<Long, SemanticHit>
    ) {
        val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16) ?: return
        val score = SemanticVectorCodec.dotProduct(queryVector, vector)
        if (!score.isFinite() || score < minScore) return

        val current = best[row.mediaId]
        if (current == null || score > current.score || (score == current.score && row.timestampMs < current.bestTimestampMs)) {
            best[row.mediaId] = SemanticHit(row.mediaId, row.timestampMs, score)
        }
    }

    private companion object {
        val MODEL_VERSION = SemanticModelConfig.MODEL_VERSION
        const val PAGE_SIZE = 128
        const val TARGETED_ELIGIBLE_LIMIT = 500
        const val IN_CHUNK_SIZE = 500
    }
}
