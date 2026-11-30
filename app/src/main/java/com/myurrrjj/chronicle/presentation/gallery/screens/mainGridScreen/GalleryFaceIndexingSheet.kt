package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import com.myurrrjj.chronicle.core.presentation.indexing.FaceIndexingStartSheet
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryState

@Composable
fun GalleryFaceIndexingSheet(
    galleryState: State<GalleryState>, onEvent: (GalleryEvent) -> Unit
) {
    val showSheet by remember(galleryState) {
        derivedStateOf(structuralEqualityPolicy()) {
            galleryState.value.showFaceIndexingSheet
        }
    }

    if (!showSheet) return

    val state = galleryState.value

    FaceIndexingStartSheet(
        initialOptions = state.faceIndexingOptions,
        progress = state.faceIndexing,
        onDismiss = {
            onEvent(GalleryEvent.DismissFaceIndexingSheet)
        },
        onStart = {
            onEvent(GalleryEvent.StartFaceIndexing(it))
        })
}