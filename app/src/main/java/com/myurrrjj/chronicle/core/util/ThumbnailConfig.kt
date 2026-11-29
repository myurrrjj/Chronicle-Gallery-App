package com.myurrrjj.chronicle.core.util

import com.myurrrjj.chronicle.domain.model.GalleryViewMode

internal object ThumbnailConfig {

    const val USE_RAW_THUMBNAILS = true

    const val USE_RAW_YEAR = true
    const val USE_RAW_MONTH = true

    const val YEAR_SIZE = 128
    const val MONTH_SIZE = 256

    const val YEAR_MAX_ITEMS = 16_384
    const val MONTH_MAX_ITEMS = 8_192

    const val STARTUP_ITEMS = 96
    const val STARTUP_TIMEOUT_MS = 8_000L

    var initialViewMode: GalleryViewMode? = null
        private set

    @Volatile
    private var benchmarkOverride: Boolean? = null

    @Volatile
    var mediaAccessGranted: Boolean = false

    val enabled: Boolean
        get() = enabledFor(YEAR_SIZE) ||
                enabledFor(MONTH_SIZE)

    val isBenchmarkComparison: Boolean
        get() = benchmarkOverride != null

    val enabledSizes: List<Int>
        get() = listOf(
            YEAR_SIZE,
            MONTH_SIZE
        ).filter { enabledFor(it) }

    fun enabledFor(size: Int): Boolean {
        val configured = when (size) {
            YEAR_SIZE -> USE_RAW_YEAR
            MONTH_SIZE -> USE_RAW_MONTH
            else -> return false
        }

        return benchmarkOverride
            ?: (USE_RAW_THUMBNAILS && configured)
    }

    fun maxItems(size: Int): Int = when (size) {
        YEAR_SIZE -> YEAR_MAX_ITEMS
        MONTH_SIZE -> MONTH_MAX_ITEMS
        else -> error("Unsupported thumbnail size: $size")
    }

    fun rawSizeFor(
        isDense: Boolean,
        isMicroCell: Boolean,
        decodePx: Int
    ): Int? {
        val size = when {
            isMicroCell -> YEAR_SIZE
            isDense -> MONTH_SIZE
            else -> return null
        }

        if (!enabledFor(size)) return null
        if (decodePx > size) return null

        return size
    }

    fun configure(
        viewMode: GalleryViewMode?,
        rawOverride: Boolean?
    ) {
        initialViewMode = viewMode
        benchmarkOverride = rawOverride
    }
}