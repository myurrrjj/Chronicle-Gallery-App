package com.myurrrjj.chronicle.domain.model


data class AppSettings(
    val autoPlayVideo: Boolean = true,
    val videoSeekSeconds: Int = 5,
    val defaultGalleryViewMode: GalleryViewMode = GalleryViewMode.DAY,
    val faceIndexingPaused: Boolean = false,
    val faceIndexingOptions: FaceIndexingOptions = FaceIndexingOptions(),
    val semanticSearchEnabled: Boolean = false,
    val semanticIndexingPaused: Boolean = false,
    val semanticDownloadWifiOnly: Boolean = true,
    val semanticIndexingSchedule: FaceIndexingSchedule = FaceIndexingSchedule.WHILE_CHARGING,
    val boostCpuWhileCharging: Boolean = false,
    val semanticStartPending: Boolean = false,
    val semanticGeneration: Long = 0L,
    val faceVideoKeyframeVersion: Int = 1,
    val semanticVideoKeyframeVersion: Int = 1,
    val semanticAutoRunLog: String = ""
)