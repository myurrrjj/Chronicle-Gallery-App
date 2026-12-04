package com.myurrrjj.chronicle.presentation.gallery.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.SuccessResult
import com.myurrrjj.chronicle.core.util.GalleryImageRequests
import com.myurrrjj.chronicle.core.util.ThumbnailConfig
import com.myurrrjj.chronicle.core.util.ThumbnailSizes
import com.myurrrjj.chronicle.domain.model.MediaAsset
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val upgradeSemaphore = Semaphore(2)

@Composable
internal fun rememberProgressiveThumbnailPainter(
    media: MediaAsset,
    decodePx: Int,
    isDense: Boolean,
    isMicroCell: Boolean,
    upgradeAllowed: Boolean,
    filterQuality: FilterQuality
): Painter {
    val context = LocalContext.current
    val imageLoader = context.imageLoader

    val rawSize = media.thumbnailCacheKey?.let {
        ThumbnailConfig.rawSizeFor(
            isDense = isDense, isMicroCell = isMicroCell
        )
    }

    val canUpgrade = rawSize != null && decodePx > rawSize

    var sharpBitmap by remember(
        imageLoader, media.uriString, media.thumbnailCacheKey, decodePx, rawSize, isMicroCell
    ) {
        mutableStateOf<Bitmap?>(
            if (canUpgrade) {
                val key = ThumbnailSizes.cacheKey(
                    media.uriString, decodePx, rgb565 = isMicroCell
                )

                imageLoader.memoryCache?.get(MemoryCache.Key(key))?.bitmap
            } else {
                null
            }
        )
    }

    if (canUpgrade && upgradeAllowed && sharpBitmap == null) {
        LaunchedEffect(
            imageLoader, media.uriString, media.thumbnailCacheKey, decodePx, isMicroCell, rawSize
        ) {
            upgradeSemaphore.withPermit {
                val request = GalleryImageRequests.nativeThumbnail(
                    context = context, media = media, size = decodePx, rgb565 = isMicroCell
                )
                val result = imageLoader.execute(request)
                currentCoroutineContext().ensureActive()
                if (result is SuccessResult) {
                    sharpBitmap = (result.drawable as? BitmapDrawable)?.bitmap
                }
            }
        }
    }
    val upgradedBitmap = sharpBitmap
    if (upgradedBitmap != null) {
        return remember(upgradedBitmap) {
            BitmapPainter(upgradedBitmap.asImageBitmap())
        }
    }
    val imageRequest = remember(
        context, media.uriString, media.thumbnailCacheKey, decodePx, isDense, isMicroCell
    ) {
        GalleryImageRequests.gridThumbnail(
            context = context,
            media = media,
            decodePx = decodePx,
            isDense = isDense,
            isMicroCell = isMicroCell
        )
    }
    return rememberAsyncImagePainter(
        model = imageRequest, contentScale = ContentScale.Crop, filterQuality = filterQuality
    )
}