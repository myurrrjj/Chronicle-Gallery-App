package com.myurrrjj.chronicle.presentation.gallery.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest

@Composable
internal fun rememberTransitionImagePainter(
    request: ImageRequest, allowUpgrade: Boolean
): Painter {
    val imageLoader = LocalContext.current.imageLoader
    var frozenPainter by remember(request, imageLoader) {
        mutableStateOf(request.placeholderMemoryCacheKey?.let { imageLoader.memoryCache?.get(it)?.bitmap }
            ?.let { BitmapPainter(it.asImageBitmap()) })
    }
    val previewPainter = rememberAsyncImagePainter(
        model = request, imageLoader = imageLoader, contentScale = ContentScale.Fit
    )
    val previewReady = previewPainter.state is AsyncImagePainter.State.Success
    LaunchedEffect(request, allowUpgrade, previewReady) {
        if (allowUpgrade && previewReady) {
            frozenPainter = null
        }
    }
    return frozenPainter ?: previewPainter
}