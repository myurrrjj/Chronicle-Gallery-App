package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.data.local.entity.SemanticEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.SemanticProcessingStatusEntity
import com.myurrrjj.chronicle.data.local.projection.SemanticStamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class SemanticVectorStoreTest {

    private class FakeSemanticDao(
        initialEmbeddings: List<SemanticEmbeddingEntity> = emptyList()
    ) : SemanticDao {

        private val embeddings = initialEmbeddings.toMutableList()
        private val statuses = mutableListOf<SemanticProcessingStatusEntity>()

        override suspend fun upsertEmbeddings(embeddings: List<SemanticEmbeddingEntity>) {
            for (item in embeddings) {
                this.embeddings.removeAll { it.mediaId == item.mediaId && it.timestampMs == item.timestampMs }
                this.embeddings.add(item)
            }
        }

        override suspend fun upsertStatuses(statuses: List<SemanticProcessingStatusEntity>) {
            for (item in statuses) {
                this.statuses.removeAll { it.mediaId == item.mediaId }
                this.statuses.add(item)
            }
        }

        override suspend fun deleteEmbeddingsForMediaIds(mediaIds: List<Long>) {
            val idSet = mediaIds.toSet()
            embeddings.removeAll { it.mediaId in idSet }
        }

        override suspend fun deleteStatusesForMediaIds(mediaIds: List<Long>) {
            val idSet = mediaIds.toSet()
            statuses.removeAll { it.mediaId in idSet }
        }

        override suspend fun getProcessedMediaIds(modelVersion: Int): List<Long> {
            return statuses.filter { it.modelVersion == modelVersion }.map { it.mediaId }
        }

        override fun observeProcessedCount(modelVersion: Int): Flow<Int> = emptyFlow()

        override suspend fun getAllEmbeddings(modelVersion: Int): List<SemanticEmbeddingEntity> {
            return embeddings.filter { it.modelVersion == modelVersion }
        }

        override suspend fun getEmbeddingStamp(modelVersion: Int): SemanticStamp {
            val matching = embeddings.filter { it.modelVersion == modelVersion }
            return SemanticStamp(
                count = matching.size,
                lastProcessedAt = matching.maxOfOrNull { it.processedAt } ?: 0L
            )
        }

        override suspend fun getEmbeddingsForMediaIds(
            modelVersion: Int,
            mediaIds: List<Long>
        ): List<SemanticEmbeddingEntity> {
            val idSet = mediaIds.toSet()
            return embeddings.filter { it.modelVersion == modelVersion && it.mediaId in idSet }
        }

        override suspend fun clearAllEmbeddings() {
            embeddings.clear()
        }

        override suspend fun clearAllStatuses() {
            statuses.clear()
        }
    }

    private fun unitQuery(): FloatArray {
        return FloatArray(SemanticModelConfig.EMBEDDING_DIM).apply {
            this[0] = 1f
        }
    }

    private fun unitCandidateWithScore(score: Float): FloatArray {
        val second = sqrt((1.0 - score.toDouble() * score.toDouble()).coerceAtLeast(0.0)).toFloat()
        return FloatArray(SemanticModelConfig.EMBEDDING_DIM).apply {
            this[0] = score
            this[1] = second
        }
    }

    private fun vectorWithFirstValue(value: Float): FloatArray {
        return FloatArray(SemanticModelConfig.EMBEDDING_DIM).apply {
            this[0] = value
        }
    }

    private fun entity(
        mediaId: Long,
        vector: FloatArray,
        timestampMs: Long = 0L
    ): SemanticEmbeddingEntity {
        return SemanticEmbeddingEntity(
            mediaId = mediaId,
            timestampMs = timestampMs,
            embeddingFp16 = SemanticVectorCodec.toByteArray(vector),
            modelVersion = SemanticModelConfig.MODEL_VERSION,
            processedAt = 1_000L
        )
    }

    @Test
    fun validCandidateBelowBaselineCutoffIsRejected() = runBlocking {
        val dao = FakeSemanticDao(
            listOf(entity(mediaId = 1L, vector = unitCandidateWithScore(0.21f)))
        )
        val store = SemanticVectorStore(dao)

        val hits = store.search(queryVector = unitQuery(), minScore = 0.22f)

        assertTrue(hits.isEmpty())
    }

    @Test
    fun validCandidatesAtAndAboveBaselineCutoffPassInDescendingOrder() = runBlocking {
        val dao = FakeSemanticDao(
            listOf(
                entity(mediaId = 1L, vector = unitCandidateWithScore(0.22f)),
                entity(mediaId = 2L, vector = unitCandidateWithScore(0.85f))
            )
        )
        val store = SemanticVectorStore(dao)

        val hits = store.search(queryVector = unitQuery(), minScore = 0.22f)

        assertEquals(listOf(2L, 1L), hits.map { it.mediaId })
        assertEquals(0.85f, hits[0].score, 1e-5f)
        assertEquals(0.22f, hits[1].score, 1e-5f)
    }

    @Test
    fun nonFiniteCandidateScoresMustBeRejected() = runBlocking {
        val dao = FakeSemanticDao(
            listOf(
                entity(mediaId = 10L, vector = vectorWithFirstValue(Float.NaN)),
                entity(mediaId = 11L, vector = vectorWithFirstValue(Float.POSITIVE_INFINITY)),
                entity(mediaId = 12L, vector = vectorWithFirstValue(Float.NEGATIVE_INFINITY)),
                entity(mediaId = 13L, vector = unitCandidateWithScore(0.50f))
            )
        )
        val store = SemanticVectorStore(dao)

        val hits = store.search(queryVector = unitQuery(), minScore = 0.22f)

        assertEquals(listOf(13L), hits.map { it.mediaId })
    }

    @Test
    fun corruptFrameMustNotDisplaceValidFrameForSameMedia() = runBlocking {
        val dao = FakeSemanticDao(
            listOf(
                entity(mediaId = 20L, timestampMs = 0L, vector = unitCandidateWithScore(0.60f)),
                entity(
                    mediaId = 20L,
                    timestampMs = 5_000L,
                    vector = vectorWithFirstValue(Float.POSITIVE_INFINITY)
                ),
                entity(mediaId = 21L, timestampMs = 0L, vector = vectorWithFirstValue(Float.NaN)),
                entity(mediaId = 21L, timestampMs = 5_000L, vector = unitCandidateWithScore(0.60f))
            )
        )
        val store = SemanticVectorStore(dao)

        val hits = store.search(queryVector = unitQuery(), minScore = 0.22f)
            .associateBy { it.mediaId }

        assertEquals(setOf(20L, 21L), hits.keys)
        assertEquals(0L, hits.getValue(20L).bestTimestampMs)
        assertEquals(5_000L, hits.getValue(21L).bestTimestampMs)
    }
}