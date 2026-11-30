package com.myurrrjj.chronicle.presentation.gallery.screens.mainGridScreen

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myurrrjj.chronicle.presentation.gallery.components.AlbumCard
import com.myurrrjj.chronicle.presentation.gallery.model.Album
import kotlinx.collections.immutable.ImmutableList

@Composable
fun SharedTransitionScope.GalleryAlbumsGrid(
    albums: ImmutableList<Album>,
    gridState: LazyGridState,
    galleryToDetailScope: AnimatedContentScope,
    animatedVisibilityScope: AnimatedContentScope,
    contentBottomPadding: Dp,
    contentStartPadding: Dp,
    onAlbumClick: (Album) -> Unit
) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 150.dp),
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
            count = albums.size, key = { index -> albums[index].name ?: "Unknown" }) { index ->
            val album = albums[index]

            AlbumCard(
                album = album,
                albumAnimatedVisibilityScope = galleryToDetailScope,
                tabAnimatedVisibilityScope = animatedVisibilityScope,
                onClick = { onAlbumClick(album) },
                modifier = Modifier.animateItem()
            )
        }
    }
}