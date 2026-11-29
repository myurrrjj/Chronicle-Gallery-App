package com.myurrrjj.chronicle.core.util

import com.myurrrjj.chronicle.domain.model.GalleryViewMode

internal object ThumbnailConfig {

    const val USE_RAW_THUMBNAILS = true

    var initialViewMode: GalleryViewMode? = null
        private set

    @Volatile
    private var benchmarkOverride: Boolean? = null

    @Volatile
    var mediaAccessGranted: Boolean = false

    val enabled: Boolean
        get() = benchmarkOverride ?: USE_RAW_THUMBNAILS

    val isBenchmarkComparison: Boolean
        get() = benchmarkOverride != null

    fun configure(
        viewMode: GalleryViewMode?,
        rawOverride: Boolean?
    ) {
        initialViewMode = viewMode
        benchmarkOverride = rawOverride
    }
}