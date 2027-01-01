package com.myurrrjj.chronicle.domain.repository

import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun updateAutoPlayVideos(enabled: Boolean)
    suspend fun updateVideoSeekSeconds(seconds: Int)
    suspend fun updateDefaultGalleryViewMode(viewMode: GalleryViewMode)

    suspend fun setPauseOnLowBattery(enabled: Boolean)
    suspend fun setPauseOnLowStorage(enabled: Boolean)
    suspend fun setBoostWhileCharging(enabled: Boolean)


    suspend fun setSemanticSearchEnabled(enabled: Boolean)
    suspend fun setSemanticDownloadWifiOnly(wifiOnly: Boolean)
    suspend fun setSemanticStartPending(pending: Boolean)
    suspend fun consumeSemanticStartPending(): Boolean
    suspend fun bumpSemanticGeneration()

    suspend fun setFaceVideoKeyframeVersion(version: Int)
    suspend fun setSemanticVideoKeyframeVersion(version: Int)
}