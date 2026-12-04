package com.myurrrjj.chronicle.presentation.gallery.components

import android.graphics.Color
import android.view.MotionEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView

@Composable
fun ZoomableImage(
    uriString: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    onTap: ((Offset) -> Unit)? = null,
    onNavigateBack: () -> Unit,
    onImageReady: () -> Unit = {}
) {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnImageReady by rememberUpdatedState(onImageReady)

    key(uriString) {
        AndroidView(factory = { ctx ->
            SubsamplingScaleImageView(ctx).apply {
                setBackgroundColor(Color.TRANSPARENT)

                setMinimumScaleType(
                    SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE
                )
                maxScale = 5f
                setDoubleTapZoomScale(1.5f)
                orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                setPanLimit(
                    SubsamplingScaleImageView.PAN_LIMIT_INSIDE
                )
                isQuickScaleEnabled = true
                setOnImageEventListener(object :
                    SubsamplingScaleImageView.DefaultOnImageEventListener() {

                    override fun onImageLoaded() {
                        currentOnImageReady()
                    }
                })

                var lastTapOffset = Offset.Zero

                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        lastTapOffset = Offset(event.x, event.y)
                    }
                    false
                }

                setOnClickListener {
                    currentOnTap?.invoke(lastTapOffset)
                }

                setImage(
                    ImageSource.uri(uriString.toUri()).tilingEnabled()
                )
            }
        }, modifier = modifier.fillMaxSize(), onReset = null, onRelease = { view ->
            view.setOnImageEventListener(null)
            view.recycle()
        })
    }
}