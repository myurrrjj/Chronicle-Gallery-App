package com.myurrrjj.chronicle.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.myurrrjj.chronicle.data.local.entity.SemanticEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.SemanticProcessingStatusEntity
import com.myurrrjj.chronicle.data.local.projection.SemanticStamp
import com.myurrrjj.chronicle.data.local.projection.SemanticStatusSnapshot
import com.myurrrjj.chronicle.data.local.projection.SemanticVectorRow
import kotlinx.coroutines.flow.Flow

@Dao
interface SemanticDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmbeddings(embeddings: List<SemanticEmbeddingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatuses(statuses: List<SemanticProcessingStatusEntity>)

    @Query("DELETE FROM semantic_embeddings WHERE mediaId IN (:mediaIds)")
    suspend fun deleteEmbeddingsForMediaIds(mediaIds: List<Long>)

    @Query("DELETE FROM semantic_processing_status WHERE mediaId IN (:mediaIds)")
    suspend fun deleteStatusesForMediaIds(mediaIds: List<Long>)

    @Transaction
    suspend fun commitProcessedBatch(
        mediaIds: List<Long>,
        embeddings: List<SemanticEmbeddingEntity>,
        statuses: List<SemanticProcessingStatusEntity>
    ) {
        if (mediaIds.isNotEmpty()) {
            deleteEmbeddingsForMediaIds(mediaIds)
        }
        if (embeddings.isNotEmpty()) {
            upsertEmbeddings(embeddings)
        }
        if (statuses.isNotEmpty()) {
            upsertStatuses(statuses)
        }
    }

    @Query("SELECT mediaId FROM semantic_processing_status WHERE modelVersion = :modelVersion AND statusState = 1")
    suspend fun getProcessedMediaIds(modelVersion: Int): List<Long>

    @Query("SELECT COUNT(*) FROM semantic_processing_status WHERE modelVersion = :modelVersion AND statusState = 1")
    fun observeProcessedCount(modelVersion: Int): Flow<Int>


    @Query("SELECT timestampMs FROM semantic_embeddings WHERE mediaId = :mediaId AND modelVersion = :modelVersion")
    suspend fun getEmbeddingTimestamps(mediaId: Long, modelVersion: Int): List<Long>

    @Query(
        """
        SELECT mediaId, contentRevision, statusState, attemptCount
        FROM semantic_processing_status
        WHERE modelVersion = :modelVersion
        """
    )
    suspend fun getStatusSnapshot(modelVersion: Int): List<SemanticStatusSnapshot>

    @Query("SELECT COUNT(*) FROM semantic_processing_status WHERE modelVersion = :modelVersion AND statusState = 3")
    suspend fun getPermanentFailureCount(modelVersion: Int): Int


    @Query("SELECT * FROM semantic_embeddings WHERE modelVersion = :modelVersion")
    suspend fun getAllEmbeddings(modelVersion: Int): List<SemanticEmbeddingEntity>

    @Query(
        """
        SELECT COUNT(*) AS count, COALESCE(MAX(processedAt), 0) AS lastProcessedAt
        FROM semantic_embeddings
        WHERE modelVersion = :modelVersion
        """
    )
    suspend fun getEmbeddingStamp(modelVersion: Int): SemanticStamp

    @Query("SELECT * FROM semantic_embeddings WHERE modelVersion = :modelVersion AND mediaId IN (:mediaIds)")
    suspend fun getEmbeddingsForMediaIds(
        modelVersion: Int, mediaIds: List<Long>
    ): List<SemanticEmbeddingEntity>

    @Query(
        """
        SELECT mediaId, timestampMs, embeddingFp16
        FROM semantic_embeddings
        WHERE modelVersion = :modelVersion
          AND (mediaId > :lastMediaId OR (mediaId = :lastMediaId AND timestampMs > :lastTimestampMs))
        ORDER BY mediaId ASC, timestampMs ASC
        LIMIT :pageSize
        """
    )
    suspend fun getVectorPage(
        modelVersion: Int, lastMediaId: Long, lastTimestampMs: Long, pageSize: Int
    ): List<SemanticVectorRow>

    @Query(
        """
        SELECT mediaId, timestampMs, embeddingFp16
        FROM semantic_embeddings
        WHERE modelVersion = :modelVersion AND mediaId IN (:mediaIds)
        """
    )
    suspend fun getVectorRowsForMediaIds(
        modelVersion: Int, mediaIds: List<Long>
    ): List<SemanticVectorRow>


    @Query("DELETE FROM semantic_embeddings")
    suspend fun clearAllEmbeddings()

    @Query("DELETE FROM semantic_processing_status")
    suspend fun clearAllStatuses()

    @Transaction
    suspend fun clearAllSemanticData() {
        clearAllEmbeddings()
        clearAllStatuses()
    }
}