package com.myurrrjj.chronicle.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.myurrrjj.chronicle.data.local.entity.FaceClusterEntity
import com.myurrrjj.chronicle.data.local.entity.FaceEmbeddingEntity
import com.myurrrjj.chronicle.data.local.entity.MediaPersonEntity
import com.myurrrjj.chronicle.data.local.entity.MediaProcessingStatusEntity
import com.myurrrjj.chronicle.data.local.projection.MediaFaceRow
import com.myurrrjj.chronicle.data.local.projection.MediaPersonLabelRow
import com.myurrrjj.chronicle.data.local.projection.NamedClusterStamp
import com.myurrrjj.chronicle.data.local.projection.PersonClusterSummary
import kotlinx.coroutines.flow.Flow

@Dao
interface FaceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmbedding(embedding: FaceEmbeddingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmbeddings(embeddings: List<FaceEmbeddingEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaProcessingStatuses(statuses: List<MediaProcessingStatusEntity>)

    @Query("select * from face_embeddings where mediaId = :mediaId order by faceIndex ASC")
    suspend fun getEmbeddingsForMedia(mediaId: Long): List<FaceEmbeddingEntity>

    @Query("SELECT * FROM face_embeddings WHERE embeddingId = :embeddingId")
    suspend fun getEmbeddingById(embeddingId: Long): FaceEmbeddingEntity?

    @Query("SELECT mediaId FROM media_processing_status")
    suspend fun getProcessedMediaIds(): List<Long>

    @Query("SELECT COUNT(*) FROM face_embeddings WHERE mediaId = :mediaId")
    suspend fun getFaceCountForMedia(mediaId: Long): Int

    @Query("DELETE FROM face_embeddings WHERE mediaId = :mediaId")
    suspend fun deleteEmbeddingsForMedia(mediaId: Long)

    @Query("SELECT * FROM face_embeddings")
    suspend fun getAllEmbeddings(): List<FaceEmbeddingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCluster(cluster: FaceClusterEntity): Long

    @Query("SELECT COUNT(*) FROM media_processing_status")
    fun observeProcessedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_processing_status")
    suspend fun getProcessedCount(): Int

    @Query("select count(*) from face_embeddings")
    fun observeFaceCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM face_embeddings")
    suspend fun getFaceCount(): Int

    @Query("select embeddingId from face_embeddings where mediaId in (:mediaIds)")
    suspend fun getEmbeddingIdsForMedia(mediaIds: List<Long>): List<Long>

    @Query("DELETE FROM face_embeddings WHERE mediaId IN (:mediaIds)")
    suspend fun deleteEmbeddingsForMediaIds(mediaIds: List<Long>)

    @Query("DELETE FROM media_processing_status WHERE mediaId IN (:mediaIds)")
    suspend fun deleteStatusesForMediaIds(mediaIds: List<Long>)

    @Transaction
    suspend fun commitProcessedBatch(
        mediaIds: List<Long>,
        embeddings: List<FaceEmbeddingEntity>,
        statuses: List<MediaProcessingStatusEntity>

    ): List<Long> {
        if (mediaIds.isNotEmpty()) {
            deleteEmbeddingsForMediaIds(mediaIds)
        }
        val insertedIds = if (embeddings.isEmpty()) {
            emptyList()
        } else {
            insertEmbeddings(embeddings)
        }
        if (statuses.isNotEmpty()) {
            insertMediaProcessingStatuses(statuses)
        }
        return insertedIds
    }

    @Query(
        """
        SELECT e.* FROM face_embeddings e
        LEFT JOIN media_person mp ON mp.embeddingId = e.embeddingId
        WHERE mp.embeddingId IS NULL
        """
    )
    suspend fun getUnclusteredEmbeddings(): List<FaceEmbeddingEntity>


    @Query("SELECT * FROM face_clusters ORDER BY personLabel COLLATE NOCASE ASC")
    fun getAllClusters(): Flow<List<FaceClusterEntity>>

    @Query("SELECT * FROM face_clusters WHERE clusterId = :clusterId")
    suspend fun getClusterById(clusterId: Long): FaceClusterEntity?


    @Query(
        """
    SELECT
        fc.*,
        cover.mediaId AS coverMediaId,
        cover.faceIndex AS coverFaceIndex,
        COUNT(DISTINCT e.mediaId) AS mediaCount

    FROM face_clusters AS fc

    LEFT JOIN media_person AS mp
        ON mp.clusterId = fc.clusterId

    LEFT JOIN face_embeddings AS e
        ON e.embeddingId = mp.embeddingId

    LEFT JOIN face_embeddings AS cover
        ON cover.embeddingId = fc.coverEmbeddingId

    GROUP BY fc.clusterId

    ORDER BY mediaCount DESC, fc.clusterId ASC
    """
    )
    fun observeClusterSummaries(): Flow<List<PersonClusterSummary>>


    @Query("UPDATE face_clusters SET personLabel = :newLabel, lastUpdatedAt = :updatedAt WHERE clusterId = :clusterId")
    suspend fun updateClusterLabel(
        clusterId: Long, newLabel: String, updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM face_clusters WHERE clusterId = :clusterId")
    suspend fun deleteCluster(clusterId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaPerson(mediaPerson: MediaPersonEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaPersons(mediaPersons: List<MediaPersonEntity>)

    @Query("SELECT embeddingId FROM media_person WHERE clusterId = :clusterId")
    suspend fun getEmbeddingIdsForCluster(clusterId: Long): List<Long>

    @Query(
        """
        SELECT DISTINCT e.mediaId 
        FROM media_person mp
        JOIN face_embeddings e ON mp.embeddingId = e.embeddingId
        WHERE mp.clusterId = :clusterId
    """
    )
    suspend fun getMediaIdsForCluster(clusterId: Long): List<Long>

    @Query(
        """
    SELECT e.* FROM face_embeddings e
    JOIN media_person mp ON e.embeddingId = mp.embeddingId
    WHERE mp.clusterId = :clusterId
"""
    )
    suspend fun getEmbeddingsForClusterId(clusterId: Long): List<FaceEmbeddingEntity>

    @Query(
        """
        SELECT DISTINCT mp.clusterId
        FROM media_person mp
        JOIN face_embeddings e ON mp.embeddingId = e.embeddingId
        WHERE e.mediaId = :mediaId
    """
    )
    suspend fun getClusterIdsForMedia(mediaId: Long): List<Long>

    @Query("DELETE FROM media_person WHERE embeddingId = :embeddingId AND clusterId = :clusterId")
    suspend fun deleteMediaPerson(embeddingId: Long, clusterId: Long)

    @Query(
        """
        SELECT COUNT(DISTINCT e.mediaId)
        FROM media_person mp
        JOIN face_embeddings e ON mp.embeddingId = e.embeddingId
        WHERE mp.clusterId = :clusterId
    """
    )
    suspend fun getMediaCountForCluster(clusterId: Long): Int

    @Query(
        """
        SELECT e.* FROM face_embeddings e
        JOIN media_person mp ON e.embeddingId = mp.embeddingId
        WHERE mp.clusterId = :clusterId
        LIMIT 1
    """
    )
    suspend fun getCoverEmbeddingForCluster(clusterId: Long): FaceEmbeddingEntity?

    @Transaction
    suspend fun deleteAllFaceData() {
        deleteAllEmbeddings()
        deleteAllClusters()
        deleteAllProcessingStatuses()
    }

    @Query("DELETE FROM media_processing_status")
    suspend fun deleteAllProcessingStatuses()

    @Query("DELETE FROM face_embeddings")
    suspend fun deleteAllEmbeddings()

    @Query("DELETE FROM face_clusters")
    suspend fun deleteAllClusters()


    @Query(
        """
        SELECT e.embeddingId AS embeddingId,
               e.faceIndex AS faceIndex,
               e.timestampMs AS timestampMs,
               fc.clusterId AS clusterId,
               fc.personLabel AS personLabel
        FROM face_embeddings e
        LEFT JOIN face_clusters fc ON fc.clusterId = (
            SELECT mp.clusterId
            FROM media_person mp
            WHERE mp.embeddingId = e.embeddingId
            ORDER BY mp.id DESC
            LIMIT 1
        )
        WHERE e.mediaId = :mediaId
        ORDER BY e.faceIndex ASC, e.embeddingId ASC
        """
    )
    suspend fun getFacesForMedia(mediaId: Long): List<MediaFaceRow>


    @Query("SELECT EXISTS(SELECT 1 FROM media_processing_status WHERE mediaId = :mediaId)")
    suspend fun isMediaProcessed(mediaId: Long): Boolean

    @Query(
        """
        SELECT DISTINCT e.mediaId AS mediaId, fc.personLabel AS personLabel
        FROM media_person mp
        JOIN face_embeddings e ON mp.embeddingId = e.embeddingId
        JOIN face_clusters fc ON mp.clusterId = fc.clusterId
        WHERE TRIM(fc.personLabel) != ''
        """
    )
    suspend fun getAllMediaPersonLabels(): List<MediaPersonLabelRow>

    @Query(
        """
        SELECT clusterId, personLabel, lastUpdatedAt
        FROM face_clusters
        WHERE TRIM(personLabel) != ''
        ORDER BY clusterId ASC
        """
    )
    suspend fun getNamedClusterStamps(): List<NamedClusterStamp>

    @Query(
        """
        SELECT DISTINCT e.mediaId
        FROM media_person mp
        JOIN face_embeddings e ON mp.embeddingId = e.embeddingId
        WHERE mp.clusterId IN (:clusterIds)
        """
    )
    suspend fun getMediaIdsForAnyCluster(clusterIds: List<Long>): List<Long>

    @Query(
        """
        SELECT e.mediaId
        FROM face_embeddings e
        LEFT JOIN media_person mp ON mp.embeddingId = e.embeddingId
        WHERE e.mediaId IN (:candidateMediaIds)
        GROUP BY e.mediaId
        HAVING SUM(
            CASE
                WHEN mp.clusterId IS NULL OR mp.clusterId NOT IN (:allowedClusterIds) THEN 1
                ELSE 0
            END
        ) = 0
        AND COUNT(DISTINCT mp.clusterId) = :expectedClusterCount
        """
    )
    suspend fun filterExclusiveMediaIds(
        candidateMediaIds: List<Long>, allowedClusterIds: List<Long>, expectedClusterCount: Int
    ): List<Long>
}