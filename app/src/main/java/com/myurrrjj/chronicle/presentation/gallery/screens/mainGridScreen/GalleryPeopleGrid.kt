package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.indexing.FaceIndexingProgressCard
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.presentation.gallery.components.EmptyStateView
import com.myurrrjj.chronicle.presentation.gallery.components.PersonClusterCard
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import kotlinx.collections.immutable.ImmutableList

@Composable
fun SharedTransitionScope.GalleryPeopleContent(
    people: ImmutableList<PersonCluster>,
    faceIndexingState: State<FaceIndexingProgress>,
    gridState: LazyGridState,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp,
    contentStartPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    GalleryPeopleIndexingProgress(
        faceIndexingState = faceIndexingState,
        contentStartPadding = contentStartPadding,
        onEvent = onEvent
    )

    if (people.isEmpty()) {
        GalleryPeopleEmptyState(
            faceIndexingState = faceIndexingState,
            contentBottomPadding = contentBottomPadding,
            onEvent = onEvent
        )
    } else {
        GalleryPeopleGrid(
            people = people,
            gridState = gridState,
            galleryToDetailScope = galleryToDetailScope,
            animatedVisibilityScope = animatedVisibilityScope,
            contentBottomPadding = contentBottomPadding,
            contentStartPadding = contentStartPadding,
            onPersonClick = {
                onEvent(GalleryEvent.OpenPerson(it))
            })
    }
}

@Composable
private fun GalleryPeopleIndexingProgress(
    faceIndexingState: State<FaceIndexingProgress>,
    contentStartPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    FaceIndexingProgressCard(
        progress = faceIndexingState.value,
        onPause = {
            onEvent(GalleryEvent.PauseFaceIndexing)
        },
        onResume = {
            onEvent(GalleryEvent.ResumeFaceIndexing)
        },
        onForceStop = {
            onEvent(GalleryEvent.ForceStopFaceIndexing)
        },
        onReset = {
            onEvent(GalleryEvent.ResetFaceIndexing)
        },
        modifier = Modifier
            .padding(start = contentStartPadding + 2.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun GalleryPeopleEmptyState(
    faceIndexingState: State<FaceIndexingProgress>,
    contentBottomPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    val canResume = faceIndexingState.value.canResume

    EmptyStateView(
        title = "Find People",
        description = "Chronicle can group your photos by the people in them. " + "It scans on this device, in the background, and you " + "can pause it whenever you need your phone.",
        buttonText = if (canResume) {
            "Resume Indexing"
        } else {
            "Start Indexing"
        },
        onClick = {
            if (faceIndexingState.value.canResume) {
                onEvent(GalleryEvent.ResumeFaceIndexing)
            } else {
                onEvent(GalleryEvent.OpenFaceIndexingSheet)
            }
        },
        modifier = Modifier.padding(top = 64.dp),
        contentBottomPadding = contentBottomPadding
    )
}

@Composable
private fun SharedTransitionScope.GalleryPeopleGrid(
    people: ImmutableList<PersonCluster>,
    gridState: LazyGridState,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp,
    contentStartPadding: Dp,
    onPersonClick: (PersonCluster) -> Unit
) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 140.dp),
        contentPadding = PaddingValues(
            top = 8.dp,
            start = 2.dp + contentStartPadding,
            end = 2.dp,
            bottom = contentBottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            count = people.size, key = { index -> people[index].id }) { index ->
            val cluster = people[index]

            PersonClusterCard(
                cluster = cluster,
                coverMedia = null,
                onClick = { onPersonClick(cluster) },
                personAnimatedVisibilityScope = galleryToDetailScope,
                tabAnimatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.animateItem()
            )
        }
    }
}