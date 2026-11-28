package com.myurrrjj.chronicle.presentation.gallery.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility as MotionVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun GalleryTopBar(
    mediaCount: Int,
    selectionMode: Boolean,
    selectedCount: Int,
    totalDisplayedCount: Int,
    scrollBehaviour: TopAppBarScrollBehavior,
    onCloseSelection: () -> Unit,
    onSettingsClick: () -> Unit,
    onSearchClick: () -> Unit,
    onMapClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    TopAppBar(
        modifier = modifier,
        expandedHeight = TopAppBarDefaults.TopAppBarExpandedHeight,
        navigationIcon = {
            MotionVisibility(
                visible = selectionMode,
                enter = fadeIn(tween(180)) +
                        expandHorizontally(
                            expandFrom = Alignment.Start,
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                exit = fadeOut(tween(120)) +
                        shrinkHorizontally(
                            shrinkTowards = Alignment.Start
                        )
            ) {
                GalleryActionButton(
                    icon = Icons.Rounded.Close,
                    description = "Exit selection",
                    onClick = onCloseSelection,
                    emphasized = false
                )
            }
        },
        title = {
            AnimatedContent(
                targetState = if (selectionMode) selectedCount else null,
                contentKey = { it != null },
                transitionSpec = {
                    (
                            fadeIn(tween(220)) +
                                    slideInVertically { it / 4 }
                            ) togetherWith (
                            fadeOut(tween(120)) +
                                    slideOutVertically { -it / 4 }
                            )
                },
                label = "GalleryTitleTransition"
            ) { count ->

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (count != null) {
                        AnimatedContent(
                            targetState = count,
                            transitionSpec = {
                                val direction =
                                    if (targetState > initialState) 1 else -1

                                (
                                        slideInVertically(
                                            animationSpec = tween(180)
                                        ) { it * direction / 2 } +
                                                fadeIn(tween(180))
                                        ) togetherWith (
                                        slideOutVertically(
                                            animationSpec = tween(150)
                                        ) { -it * direction / 2 } +
                                                fadeOut(tween(150))
                                        )
                            },
                            label = "SelectionCount"
                        ) { animatedCount ->
                            Text(
                                text = "$animatedCount selected",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = "of $totalDisplayedCount items",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = "Your Chronicles",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = "$mediaCount items",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        },
        actions = {
            MotionVisibility(
                visible = !selectionMode,
                enter = fadeIn(tween(220)) +
                        expandHorizontally(
                            expandFrom = Alignment.End,
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ),
                exit = fadeOut(tween(120)) +
                        shrinkHorizontally(
                            shrinkTowards = Alignment.End
                        )
            ) {
                Row(
                    modifier = Modifier.padding(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GalleryActionButton(
                        icon = Icons.Rounded.Map,
                        description = "Photo map",
                        onClick = onMapClicked
                    )

                    GalleryActionButton(
                        icon = Icons.Rounded.Search,
                        description = "Search",
                        onClick = onSearchClick,
                        emphasized = true
                    )

                    GalleryActionButton(
                        icon = Icons.Rounded.Settings,
                        description = "Settings",
                        onClick = onSettingsClick
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = colors.onSurface,
            actionIconContentColor = colors.onSurfaceVariant
        ),
        scrollBehavior = scrollBehaviour
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GalleryActionButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    emphasized: Boolean = false
) {
    val colors = MaterialTheme.colorScheme

    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(
            shape = RoundedCornerShape(
                if (emphasized) 24.dp else 16.dp
            ),
            pressedShape = RoundedCornerShape(8.dp)
        ),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = if (emphasized) {
                colors.primaryContainer
            } else {
                colors.surfaceContainerHighest
            },
            contentColor = if (emphasized) {
                colors.onPrimaryContainer
            } else {
                colors.onSurfaceVariant
            }
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description
        )
    }
}