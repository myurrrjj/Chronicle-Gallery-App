package com.myurrrjj.chronicle.core.util

import android.content.Context
import android.graphics.Bitmap
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.myurrrjj.chronicle.domain.model.MediaAsset

internal object GalleryImageRequests {

    fun gridThumbnail(
        context: Context, media: MediaAsset, decodePx: Int, isDense: Boolean, isMicroCell: Boolean
    ): ImageRequest {
        val revision = media.thumbnailCacheKey

        val rawSize = revision?.let {
            ThumbnailConfig.rawSizeFor(
                isDense = isDense, isMicroCell = isMicroCell
            )
        }

        if (revision == null || rawSize == null) {
            return nativeThumbnail(
                context = context, media = media, size = decodePx, rgb565 = isMicroCell
            )
        }

        return ImageRequest.Builder(context).data(media.uriString).size(rawSize)
            .bitmapConfig(Bitmap.Config.RGB_565).memoryCacheKey(
                ThumbnailSizes.rawCacheKey(revision, rawSize)
            ).setParameter("is_thumbnail", true).setParameter(
                "raw_thumbnail_key", revision, memoryCacheKey = null
            ).setParameter(
                "raw_thumbnail_size", rawSize, memoryCacheKey = null
            ).build()
    }

    fun nativeThumbnail(
        context: Context,
        media: MediaAsset,
        size: Int,
        rgb565: Boolean = false,
        placeholderKey: MemoryCache.Key? = null,
        crossfade: Boolean = false
    ): ImageRequest {
        return ImageRequest.Builder(context).data(media.uriString).size(size).bitmapConfig(
            if (rgb565) Bitmap.Config.RGB_565
            else Bitmap.Config.ARGB_8888
        ).memoryCacheKey(
            ThumbnailSizes.cacheKey(
                media.uriString, size, rgb565
            )
        ).placeholderMemoryCacheKey(placeholderKey).setParameter("is_thumbnail", true)
            .crossfade(crossfade).build()
    }

    fun detailPreview(
        context: Context, media: MediaAsset, width: Int, height: Int
    ): ImageRequest {
        val cachedKey = ThumbnailSizes.findCachedThumbnailKey(
            imageLoader = context.imageLoader,
            uriString = media.uriString,
            rawRevision = media.thumbnailCacheKey.takeUnless { media.isVideo })

        if (media.isVideo) {
            return nativeThumbnail(
                context = context,
                media = media,
                size = ThumbnailSizes.MAX_EDGE,
                placeholderKey = cachedKey,
                crossfade = false
            )
        }

        return ImageRequest.Builder(context).data(media.uriString).size(width, height)
            .memoryCacheKey(
                ThumbnailSizes.fullCacheKey(
                    media.uriString, media.thumbnailCacheKey
                )
            ).placeholderMemoryCacheKey(cachedKey).crossfade(false).build()
    }
}