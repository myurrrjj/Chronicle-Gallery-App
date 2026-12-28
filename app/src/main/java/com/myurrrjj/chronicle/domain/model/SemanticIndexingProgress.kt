package com.myurrrjj.chronicle.domain.model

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

enum class SemanticIndexingStatus {
    IDLE, QUEUED, RUNNING, PAUSING, PAUSED, COMPLETED, FAILED
}

data class SemanticIndexingProgress(
    val status: SemanticIndexingStatus = SemanticIndexingStatus.IDLE,
    val processed: Int = 0,
    val total: Int = 0,
    val currentItem: String? = null,
    val message: String? = null
) {
    val pending: Int
        get() = (total - processed).coerceAtLeast(0)

    val progressFraction: Float
        get() = if (total > 0) {
            (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}