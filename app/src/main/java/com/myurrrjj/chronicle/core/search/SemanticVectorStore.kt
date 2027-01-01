package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class SemanticHit(
    val mediaId: Long,
    val bestTimestampMs: Long,
    val score: Float
)

@Singleton
class SemanticVectorStore @Inject constructor(
    private val semanticDao: SemanticDao
) {

    private data class VectorEntry(
        val mediaId: Long,
        val timestampMs: Long,
        val vector: FloatArray
    )

    private val lock = Mutex()
    private var entries: List<VectorEntry> = emptyList()
    private var loadedCount = -1
    private var loadedStamp = -1L

    suspend fun search(
        queryVector: FloatArray,
        topK: Int = 100,
        minScore: Float = 0.22f
    ): List<SemanticHit> {
        val snapshot = loadEntries()
        if (snapshot.isEmpty()) return emptyList()
        val best = HashMap<Long, SemanticHit>()
        for (entry in snapshot) {
            val score = SemanticVectorCodec.dotProduct(queryVector, entry.vector)
            if (!score.isFinite()) continue
            if (score < minScore) continue

            val current = best[entry.mediaId]
            if (current == null || score > current.score) {
                best[entry.mediaId] = SemanticHit(
                    mediaId = entry.mediaId,
                    bestTimestampMs = entry.timestampMs,
                    score = score
                )
            }
        }

        return best.values.sortedByDescending { it.score }.take(topK)
    }

    suspend fun clear() = lock.withLock {
        entries = emptyList()
        loadedCount = -1
        loadedStamp = -1L
    }

    private suspend fun loadEntries(): List<VectorEntry> = lock.withLock {

        val stamp = semanticDao.getEmbeddingStamp(SemanticModelConfig.MODEL_VERSION)
        if (stamp.count == loadedCount && stamp.lastProcessedAt == loadedStamp) return entries

        entries =
            semanticDao.getAllEmbeddings(SemanticModelConfig.MODEL_VERSION).mapNotNull { row ->
                val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16)
                    ?: return@mapNotNull null
                VectorEntry(row.mediaId, row.timestampMs, vector)
            }

        loadedCount = stamp.count
        loadedStamp = stamp.lastProcessedAt
        entries
    }
}
