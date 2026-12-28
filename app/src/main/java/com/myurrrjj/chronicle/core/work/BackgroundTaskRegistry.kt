package com.myurrrjj.chronicle.core.work

import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.FaceIndexingStatus
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.model.SemanticIndexingProgress
import com.myurrrjj.chronicle.domain.model.SemanticIndexingStatus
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


data class BackgroundTasksSnapshot(
    val face: FaceIndexingProgress = FaceIndexingProgress(),
    val location: LocationIndexingProgress = LocationIndexingProgress(),
    val search: SearchIndexingStatus = SearchIndexingStatus(),
    val thumbnails: ThumbnailWarmupProgress = ThumbnailWarmupProgress(),
    val modelDownload: ModelDownloadProgress = ModelDownloadProgress(),
    val semantic: SemanticIndexingProgress = SemanticIndexingProgress()


)


@Singleton
class BackgroundTaskRegistry @Inject constructor(
) {

    private val _snapshot = MutableStateFlow(BackgroundTasksSnapshot())
    val snapshot: StateFlow<BackgroundTasksSnapshot> = _snapshot.asStateFlow()

    private val _faceState = MutableStateFlow(FaceIndexingProgress())
    val faceState: StateFlow<FaceIndexingProgress> = _faceState.asStateFlow()

    private val _locationState = MutableStateFlow(LocationIndexingProgress())
    val locationState: StateFlow<LocationIndexingProgress> = _locationState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchIndexingStatus())
    val searchState: StateFlow<SearchIndexingStatus> = _searchState.asStateFlow()

    private val _thumbnailState = MutableStateFlow(ThumbnailWarmupProgress())
    val thumbnailState: StateFlow<ThumbnailWarmupProgress> = _thumbnailState.asStateFlow()

    private val _modelDownloadState = MutableStateFlow(ModelDownloadProgress())
    val modelDownloadState: StateFlow<ModelDownloadProgress> = _modelDownloadState.asStateFlow()

    private val _semanticState = MutableStateFlow(SemanticIndexingProgress())
    val semanticState: StateFlow<SemanticIndexingProgress> = _semanticState.asStateFlow()


    //FACE INDEXING
    fun beginFace(total: Int, processed: Int, facesFound: Int) {
        val next = FaceIndexingProgress(
            status = FaceIndexingStatus.RUNNING,
            processed = processed,
            total = total,
            facesFound = facesFound,
            currentItem = null,
            message = null
        )
        _faceState.value = next
        _snapshot.update { it.copy(face = next) }
    }

    fun reportFace(processed: Int, total: Int, facesFound: Int, currentItem: String?) {
        _faceState.update {
            it.copy(
                status = FaceIndexingStatus.RUNNING,
                processed = processed,
                total = total,
                facesFound = facesFound,
                currentItem = currentItem,
                message = null
            )
        }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun requestFacePause() {
        _faceState.update {
            it.copy(
                status = FaceIndexingStatus.PAUSING, message = "Finishing the current batch…"
            )
        }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun confirmFacePaused(processed: Int, total: Int, message: String? = null) {
        _faceState.update {
            it.copy(
                status = FaceIndexingStatus.PAUSED,
                processed = processed,
                total = total,
                currentItem = null,
                message = message
            )
        }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun setFaceStatus(status: FaceIndexingStatus, message: String? = null) {
        _faceState.update { it.copy(status = status, message = message) }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun completeFace(total: Int) {
        _faceState.update {
            it.copy(
                status = FaceIndexingStatus.COMPLETED,
                processed = total,
                total = total,
                currentItem = null,
                message = null
            )
        }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun failFace(message: String) {
        _faceState.update {
            it.copy(
                status = FaceIndexingStatus.FAILED, currentItem = null, message = message
            )
        }
        _snapshot.update { it.copy(face = _faceState.value) }
    }

    fun resetFace() {
        val fresh = FaceIndexingProgress()
        _faceState.value = fresh
        _snapshot.update { it.copy(face = fresh) }
    }


    //LOCATION INDEXING
    fun beginLocation(total: Int, processed: Int) {
        val next = LocationIndexingProgress(
            isRunning = true, processed = processed, total = total, message = null
        )
        _locationState.value = next
        _snapshot.update { it.copy(location = next) }
    }

    fun reportLocation(processed: Int, total: Int) {
        _locationState.update {
            it.copy(isRunning = true, processed = processed, total = total)
        }
        _snapshot.update { it.copy(location = _locationState.value) }
    }

    fun finishLocation() {
        _locationState.update {
            it.copy(isRunning = false, processed = it.total, message = null)
        }
        _snapshot.update { it.copy(location = _locationState.value) }
    }

    fun failLocation(message: String) {
        _locationState.update { it.copy(isRunning = false, message = message) }
        _snapshot.update { it.copy(location = _locationState.value) }
    }


    //SEARCH
    fun updateSearchStatus(isRunning: Boolean, error: String?) {
        val next = SearchIndexingStatus(isRunning = isRunning, error = error)
        _searchState.value = next
        _snapshot.update { it.copy(search = next) }
    }


    //THUMBNAIL
    fun reportThumbnails(isRunning: Boolean, processed: Int, total: Int) {
        val next = ThumbnailWarmupProgress(
            isRunning = isRunning, processed = processed, total = total
        )
        _thumbnailState.value = next
        _snapshot.update { it.copy(thumbnails = next) }
    }


    //SEMANTIC SEARCH
    fun queueModelDownload() {
        _modelDownloadState.update {
            it.copy(status = ModelDownloadStatus.QUEUED, error = null)
        }
        _snapshot.update { it.copy(modelDownload = _modelDownloadState.value) }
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
        _snapshot.update { it.copy(modelDownload = _modelDownloadState.value) }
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
        _snapshot.update { it.copy(modelDownload = _modelDownloadState.value) }
    }

    fun failModelDownload(message: String) {
        _modelDownloadState.update {
            it.copy(status = ModelDownloadStatus.FAILED, error = message)
        }
        _snapshot.update { it.copy(modelDownload = _modelDownloadState.value) }
    }

    fun resetModelDownload() {
        val fresh = ModelDownloadProgress()
        _modelDownloadState.value = fresh
        _snapshot.update { it.copy(modelDownload = fresh) }
    }

    fun beginSemantic(total: Int, processed: Int) {
        val next = SemanticIndexingProgress(
            status = SemanticIndexingStatus.RUNNING, processed = processed, total = total
        )
        _semanticState.value = next
        _snapshot.update { it.copy(semantic = next) }
    }

    fun reportSemantic(processed: Int, total: Int, currentItem: String?) {
        _semanticState.update {
            it.copy(
                status = SemanticIndexingStatus.RUNNING,
                processed = processed,
                total = total,
                currentItem = currentItem,
                message = null
            )
        }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun requestSemanticPause() {
        _semanticState.update {
            it.copy(
                status = SemanticIndexingStatus.PAUSING, message = "Finishing the current batch…"
            )
        }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun confirmSemanticPaused(processed: Int, total: Int, message: String? = null) {
        _semanticState.update {
            it.copy(
                status = SemanticIndexingStatus.PAUSED,
                processed = processed,
                total = total,
                currentItem = null,
                message = message
            )
        }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun setSemanticStatus(status: SemanticIndexingStatus, message: String? = null) {
        _semanticState.update { it.copy(status = status, message = message) }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun completeSemantic(total: Int) {
        _semanticState.update {
            it.copy(
                status = SemanticIndexingStatus.COMPLETED,
                processed = total,
                total = total,
                currentItem = null,
                message = null
            )
        }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun failSemantic(message: String) {
        _semanticState.update {
            it.copy(
                status = SemanticIndexingStatus.FAILED, currentItem = null, message = message
            )
        }
        _snapshot.update { it.copy(semantic = _semanticState.value) }
    }

    fun resetSemantic() {
        val fresh = SemanticIndexingProgress()
        _semanticState.value = fresh
        _snapshot.update { it.copy(semantic = fresh) }
    }


}