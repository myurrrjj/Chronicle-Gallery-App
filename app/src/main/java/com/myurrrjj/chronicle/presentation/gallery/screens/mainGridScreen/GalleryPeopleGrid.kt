package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.core.presentation.indexing.PeopleIndexingBanner
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.presentation.gallery.components.PersonClusterCard
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import kotlinx.collections.immutable.ImmutableList

@Composable
fun SharedTransitionScope.GalleryPeopleContent(
    people: ImmutableList<PersonCluster>,
    peopleIndexingState: State<IndexingProgress>,
    gridState: LazyGridState,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp,
    contentStartPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    GalleryPeopleIndexingProgress(
        peopleIndexingState = peopleIndexingState,
        contentStartPadding = contentStartPadding,
        onEvent = onEvent
    )

    if (people.isEmpty()) {
        GalleryPeopleEmptyState(
            peopleIndexingState = peopleIndexingState,
            contentStartPadding = contentStartPadding,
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
    peopleIndexingState: State<IndexingProgress>,
    contentStartPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    PeopleIndexingBanner(
        progress = peopleIndexingState.value,
        onIndexNow = { onEvent(GalleryEvent.StartPeopleSuperBoost) },
        onStop = { onEvent(GalleryEvent.StopSuperBoost) },
        modifier = Modifier
            .padding(start = contentStartPadding + 8.dp, end = 8.dp, top = 2.dp, bottom = 4.dp)
    )
}

@Composable
private fun GalleryPeopleEmptyState(
    peopleIndexingState: State<IndexingProgress>,
    contentStartPadding: Dp,
    contentBottomPadding: Dp,
    onEvent: (GalleryEvent) -> Unit
) {
    val progress = peopleIndexingState.value
    val pending = progress.pending > 0

    GalleryEmptyState(
        icon = Icons.Rounded.Face,
        contentStartPadding = contentStartPadding,
        title = "Find People",
        description = "Chronicle can group your photos by the people in them. It scans on this device, in the background, and keeps going on its own.",
        buttonText = if (pending) "Index now" else "Refreshing…",
        onClick = {
            if (pending) {
                onEvent(GalleryEvent.StartPeopleSuperBoost)
            }
        },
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
    val tileColor = MaterialTheme.colorScheme.surfaceContainerLow
    val tileShape = RoundedCornerShape(24.dp)
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 120.dp),
        contentPadding = PaddingValues(
            top = 8.dp,
            start = 8.dp + contentStartPadding,
            end = 8.dp,
            bottom = contentBottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                modifier = Modifier
                    .animateItem()
                    .background(tileColor, tileShape)
            )
        }
    }
}