package com.myurrrjj.chronicle.domain.repository

import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.FaceIndexingOptions
import com.myurrrjj.chronicle.domain.model.FaceIndexingSchedule
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun updateAutoPlayVideos(enabled: Boolean)
    suspend fun updateVideoSeekSeconds(seconds: Int)
    suspend fun updateDefaultGalleryViewMode(viewMode: GalleryViewMode)

    suspend fun setFaceIndexingPaused(paused: Boolean)

    suspend fun updateFaceIndexingOptions(options: FaceIndexingOptions)

    suspend fun setSemanticSearchEnabled(enabled: Boolean)
    suspend fun setSemanticIndexingPaused(paused: Boolean)
    suspend fun setSemanticDownloadWifiOnly(wifiOnly: Boolean)
    suspend fun setSemanticIndexingSchedule(schedule: FaceIndexingSchedule)
    suspend fun setBoostCpuWhileCharging(enabled: Boolean)
    suspend fun setSemanticStartPending(pending: Boolean)
    suspend fun consumeSemanticStartPending(): Boolean
    suspend fun bumpSemanticGeneration()

    suspend fun setFaceVideoKeyframeVersion(version: Int)
    suspend fun setSemanticVideoKeyframeVersion(version: Int)
    suspend fun appendSemanticAutoRunLog(entry: String)
}