package com.myurrrjj.chronicle.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "semantic_processing_status", indices = [Index(value = ["modelVersion"])]
)
data class SemanticProcessingStatusEntity(
    @PrimaryKey val mediaId: Long,
    val modelVersion: Int,
    val keyframeCount: Int = 1,
    val processedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "") val contentRevision: String = "",
    @ColumnInfo(defaultValue = "1") val statusState: Int = STATUS_COMPLETED,
    @ColumnInfo(defaultValue = "0") val attemptCount: Int = 0
) {
    companion object {
        const val STATUS_COMPLETED = 1
        const val STATUS_RETRYABLE = 2
        const val STATUS_PERMANENT_FAIL = 3
    }
}