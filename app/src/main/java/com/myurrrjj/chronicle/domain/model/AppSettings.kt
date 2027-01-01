package com.myurrrjj.chronicle.domain.model


data class AppSettings(
    val autoPlayVideo: Boolean = true,
    val videoSeekSeconds: Int = 5,
    val defaultGalleryViewMode: GalleryViewMode = GalleryViewMode.DAY,
    val indexing: IndexingPreferences = IndexingPreferences(),
    val semanticSearchEnabled: Boolean = false,
    val semanticDownloadWifiOnly: Boolean = true,
    val semanticStartPending: Boolean = false,
    val semanticGeneration: Long = 0L,
    val faceVideoKeyframeVersion: Int = 1,
    val semanticVideoKeyframeVersion: Int = 1
)