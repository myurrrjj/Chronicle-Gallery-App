package com.myurrrjj.chronicle.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "semantic_embeddings",
    primaryKeys = ["mediaId", "timestampMs"],
    indices = [Index(value = ["mediaId"]), Index(value = ["modelVersion"])]
)
data class SemanticEmbeddingEntity(
    val mediaId: Long,
    val timestampMs: Long = 0L,
    val embeddingFp16: ByteArray,
    val modelVersion: Int,
    val processedAt: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SemanticEmbeddingEntity
        if (mediaId != other.mediaId) return false
        if (timestampMs != other.timestampMs) return false
        if (!embeddingFp16.contentEquals(other.embeddingFp16)) return false
        if (modelVersion != other.modelVersion) return false
        if (processedAt != other.processedAt) return false
        return true

    }

    override fun hashCode(): Int {
        var result = mediaId.hashCode()
        result = 31 * result + timestampMs.hashCode()
        result = 31 * result + embeddingFp16.contentHashCode()
        result = 31 * result + modelVersion
        result = 31 * result + processedAt.hashCode()
        return result
    }
}