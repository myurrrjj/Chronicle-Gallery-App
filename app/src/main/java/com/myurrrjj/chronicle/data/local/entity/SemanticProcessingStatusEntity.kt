package com.myurrrjj.chronicle.data.local.entity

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
    val processedAt: Long = System.currentTimeMillis()
)