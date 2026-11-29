package com.myurrrjj.chronicle.core.util

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import coil.ImageLoader
import coil.memory.MemoryCache
import kotlin.math.max

object ThumbnailSizes {

    const val MAX_EDGE = 512
    const val FACE_CROP_PX = 384

    private val BUCKETS_DESC =
        intArrayOf(512, 384, 320, 256, 192, 128)

    fun decodePxForGrid(
        density: Density,
        availableWidthDp: Dp,
        minCellDp: Dp,
        spacingDp: Dp
    ): Int = with(density) {

        val availablePx = max(
            1,
            availableWidthDp.roundToPx()
        )

        val minCellPx = max(
            1,
            minCellDp.roundToPx()
        )

        val spacingPx = spacingDp.roundToPx()

        val columns = max(
            1,
            (availablePx + spacingPx) /
                    (minCellPx + spacingPx)
        )

        val cellPx = max(
            1,
            (
                    availablePx -
                            spacingPx * (columns - 1)
                    ) / columns
        )

        bucketPx(cellPx)
    }

    fun rawCacheKey(
        revision: String,
        size: Int = 128
    ): String =
        "raw565:v1:$size:$revision"

    fun bucketPx(px: Int): Int = when {
        px <= 128 -> 128
        px <= 192 -> 192
        px <= 256 -> 256
        px <= 320 -> 320
        px <= 384 -> 384
        else -> MAX_EDGE
    }

    fun cacheKey(
        uriString: String,
        px: Int,
        rgb565: Boolean = false
    ): String =
        if (rgb565) {
            "thumb565:$px:$uriString"
        } else {
            "thumb:$px:$uriString"
        }

    fun fullCacheKey(
        uriString: String,
        revision: String? = null
    ): String =
        if (revision == null) {
            "full:$uriString"
        } else {
            "full:$revision:$uriString"
        }

    fun faceCacheKey(
        path: String,
        px: Int
    ): String =
        "face:$px:$path"

    fun findCachedThumbnailKey(
        imageLoader: ImageLoader,
        uriString: String,
        rawRevision: String? = null
    ): MemoryCache.Key? {

        val memoryCache =
            imageLoader.memoryCache ?: return null

        for (bucket in BUCKETS_DESC) {
            val candidate = MemoryCache.Key(
                cacheKey(
                    uriString,
                    bucket,
                    rgb565 = false
                )
            )

            if (memoryCache[candidate] != null) {
                return candidate
            }
        }

        for (bucket in BUCKETS_DESC) {
            val candidate = MemoryCache.Key(
                cacheKey(
                    uriString,
                    bucket,
                    rgb565 = true
                )
            )

            if (memoryCache[candidate] != null) {
                return candidate
            }
        }

        if (rawRevision != null) {
            for (
            size in intArrayOf(
                ThumbnailConfig.MONTH_SIZE,
                ThumbnailConfig.YEAR_SIZE
            )
            ) {
                if (!ThumbnailConfig.enabledFor(size)) {
                    continue
                }

                val candidate = MemoryCache.Key(
                    rawCacheKey(rawRevision, size)
                )

                if (memoryCache[candidate] != null) {
                    return candidate
                }
            }
        }

        return null
    }
}