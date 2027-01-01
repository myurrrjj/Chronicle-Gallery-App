package com.myurrrjj.chronicle.domain.model

import kotlinx.serialization.Serializable

enum class IndexingPipeline {
    PEOPLE, SMART_SEARCH
}

enum class IndexingState {
    IDLE, QUEUED, RUNNING, WAITING, COMPLETED, FAILED
}

enum class IndexingTrigger(val label: String) {
    PERIODIC("Automatic · periodic"), APP_OPEN("Automatic · app opened"), MODEL_READY("Automatic · model downloaded"), SWITCHED_ON(
        "Automatic · you turned it on"
    ),
    REINDEX("You asked to re-index"), SUPER_BOOST("Super Boost")
}

enum class IndexingOutcome {
    COMPLETED, PARTIAL, CANCELLED, FAILED
}

@Serializable
data class IndexingRun(
    val id: Long,
    val pipeline: IndexingPipeline,
    val trigger: IndexingTrigger,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val processed: Int,
    val total: Int,
    val outcome: IndexingOutcome,
    val note: String? = null
) {
    val durationMs: Long get() = (endedAtMs - startedAtMs).coerceAtLeast(0L)
}

data class IndexingPreferences(
    val pauseOnLowBattery: Boolean = true,
    val pauseOnLowStorage: Boolean = true,
    val boostWhileCharging: Boolean = false
)

data class IndexingProgress(
    val pipeline: IndexingPipeline = IndexingPipeline.PEOPLE,
    val state: IndexingState = IndexingState.IDLE,
    val processed: Int = 0,
    val total: Int = 0,
    val facesFound: Int = 0,
    val currentItem: String? = null,
    val message: String? = null,
    val superBoost: Boolean = false,
    val lastRun: IndexingRun? = null
) {
    val pending: Int get() = (total - processed).coerceAtLeast(0)
    val progressFraction: Float
        get() = if (total > 0) (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val isBusy: Boolean
        get() = state == IndexingState.RUNNING || state == IndexingState.QUEUED
    val isDone: Boolean
        get() = total > 0 && pending == 0
}

enum class ModelDownloadStatus {
    NOT_DOWNLOADED, QUEUED, DOWNLOADING, DOWNLOADED, FAILED
}

data class ModelDownloadProgress(
    val status: ModelDownloadStatus = ModelDownloadStatus.NOT_DOWNLOADED,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}


