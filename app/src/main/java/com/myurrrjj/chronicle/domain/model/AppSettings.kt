package com.myurrrjj.chronicle.domain.model


data class AppSettings(
    val autoPlayVideo: Boolean = true,
    val videoSeekSeconds: Int = 5,
    val defaultGalleryViewMode: GalleryViewMode = GalleryViewMode.DAY,
    val faceIndexingPaused: Boolean = false,
    val faceIndexingOptions: FaceIndexingOptions = FaceIndexingOptions()


)