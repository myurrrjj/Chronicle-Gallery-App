package com.myurrrjj.chronicle.core.work

import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingState
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class LocationIndexingProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val message: String? = null
)

data class SearchIndexingStatus(
    val isRunning: Boolean = false, val error: String? = null
)

data class ThumbnailWarmupProgress(
    val isRunning: Boolean = false, val processed: Int = 0, val total: Int = 0
)

@Singleton
class BackgroundTaskRegistry @Inject constructor() {

    private val _indexing = MutableStateFlow<Map<IndexingPipeline, IndexingProgress>>(emptyMap())
    val indexing: StateFlow<Map<IndexingPipeline, IndexingProgress>> = _indexing.asStateFlow()

    private val _locationState = MutableStateFlow(LocationIndexingProgress())
    val locationState: StateFlow<LocationIndexingProgress> = _locationState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchIndexingStatus())
    val searchState: StateFlow<SearchIndexingStatus> = _searchState.asStateFlow()

    private val _thumbnailState = MutableStateFlow(ThumbnailWarmupProgress())
    val thumbnailState: StateFlow<ThumbnailWarmupProgress> = _thumbnailState.asStateFlow()

    private val _modelDownloadState = MutableStateFlow(ModelDownloadProgress())
    val modelDownloadState: StateFlow<ModelDownloadProgress> = _modelDownloadState.asStateFlow()

    fun begin(pipeline: IndexingPipeline, total: Int, processed: Int, facesFound: Int = 0) {
        set(pipeline) {
            it.copy(
                state = IndexingState.RUNNING,
                processed = processed,
                total = total,
                facesFound = facesFound,
                currentItem = null,
                message = null
            )
        }
    }

    fun report(
        pipeline: IndexingPipeline,
        processed: Int,
        total: Int,
        currentItem: String?,
        facesFound: Int = 0
    ) {
        set(pipeline) {
            it.copy(
                state = IndexingState.RUNNING,
                processed = processed,
                total = total,
                facesFound = facesFound,
                currentItem = currentItem,
                message = null
            )
        }
    }

    fun complete(pipeline: IndexingPipeline, total: Int) {
        set(pipeline) {
            it.copy(
                state = IndexingState.COMPLETED,
                processed = total,
                total = total,
                currentItem = null,
                message = null
            )
        }
    }

    fun waitForNextRun(pipeline: IndexingPipeline, processed: Int, total: Int, message: String) {
        set(pipeline) {
            it.copy(
                state = IndexingState.WAITING,
                processed = processed,
                total = total,
                currentItem = null,
                message = message
            )
        }
    }

    fun fail(pipeline: IndexingPipeline, message: String) {
        set(pipeline) {
            it.copy(state = IndexingState.FAILED, currentItem = null, message = message)
        }
    }

    fun reset(pipeline: IndexingPipeline) {
        set(pipeline) { IndexingProgress(pipeline = pipeline) }
    }

    private inline fun set(
        pipeline: IndexingPipeline, transform: (IndexingProgress) -> IndexingProgress
    ) {
        _indexing.update { current ->
            val existing = current[pipeline] ?: IndexingProgress(pipeline = pipeline)
            current + (pipeline to transform(existing))
        }
    }

    fun beginLocation(total: Int, processed: Int) {
        _locationState.value = LocationIndexingProgress(
            isRunning = true, processed = processed, total = total, message = null
        )
    }

    fun reportLocation(processed: Int, total: Int) {
        _locationState.update { it.copy(isRunning = true, processed = processed, total = total) }
    }

    fun finishLocation() {
        _locationState.update { it.copy(isRunning = false, processed = it.total, message = null) }
    }

    fun failLocation(message: String) {
        _locationState.update { it.copy(isRunning = false, message = message) }
    }

    fun updateSearchStatus(isRunning: Boolean, error: String?) {
        _searchState.value = SearchIndexingStatus(isRunning = isRunning, error = error)
    }

    fun reportThumbnails(isRunning: Boolean, processed: Int, total: Int) {
        _thumbnailState.value = ThumbnailWarmupProgress(
            isRunning = isRunning, processed = processed, total = total
        )
    }

    fun queueModelDownload() {
        _modelDownloadState.update {
            it.copy(status = ModelDownloadStatus.QUEUED, error = null)
        }
    }

    fun reportModelDownload(bytesDownloaded: Long, totalBytes: Long) {
        _modelDownloadState.update {
            it.copy(
                status = ModelDownloadStatus.DOWNLOADING,
                bytesDownloaded = bytesDownloaded,
                totalBytes = if (totalBytes > 0L) totalBytes else it.totalBytes,
                error = null
            )
        }
    }

    fun completeModelDownload(totalBytes: Long) {
        _modelDownloadState.update {
            it.copy(
                status = ModelDownloadStatus.DOWNLOADED,
                bytesDownloaded = totalBytes,
                totalBytes = totalBytes,
                error = null
            )
        }
    }

    fun failModelDownload(message: String) {
        _modelDownloadState.update {
            it.copy(status = ModelDownloadStatus.FAILED, error = message)
        }
    }

    fun resetModelDownload() {
        _modelDownloadState.value = ModelDownloadProgress()
    }
}