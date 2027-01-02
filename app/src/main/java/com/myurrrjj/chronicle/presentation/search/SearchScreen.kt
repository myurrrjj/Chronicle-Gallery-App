@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.myurrrjj.chronicle.presentation.search

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.myurrrjj.chronicle.core.search.AmbiguousPersonMatch
import com.myurrrjj.chronicle.core.util.FaceCropLocator
import com.myurrrjj.chronicle.core.util.ThumbnailSizes
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.presentation.gallery.GalleryViewModel
import com.myurrrjj.chronicle.presentation.gallery.components.ContextualSelectionBar
import com.myurrrjj.chronicle.presentation.gallery.components.DetailAction
import com.myurrrjj.chronicle.presentation.gallery.components.DetailFloatingBar
import com.myurrrjj.chronicle.presentation.gallery.components.UniversalMediaGrid
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.search.contract.SearchDisplayState
import com.myurrrjj.chronicle.presentation.search.contract.SearchEffect
import com.myurrrjj.chronicle.presentation.search.contract.SearchEvent
import com.myurrrjj.chronicle.presentation.search.contract.SearchState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun SearchScreen(
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateToDetail: (Long, Long?) -> Unit,
    onNavigateBack: () -> Unit,
    viewModel: SearchViewModel,
    galleryViewModel: GalleryViewModel,
    sharedTransitionScope: SharedTransitionScope
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeSharedMediaId by remember(galleryViewModel) {
        galleryViewModel.uiState.map { it.interactionState.activeSharedMediaId }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)

    LaunchedEffect(galleryViewModel, viewModel) {
        galleryViewModel.uiState.map {
            if (it.configState.hasPermission) {
                it.contentState.masterMediaList
            } else {
                emptyList()
            }
        }.distinctUntilChanged().collect {
            viewModel.updateMedia(it)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is SearchEffect.NavigateToDetail -> {
                    val state = viewModel.uiState.value
                    val results = if (state.isRelevanceOrdered) state.rankedResults
                    else state.groupedResults.values.flatten()
                    galleryViewModel.setEvent(
                        GalleryEvent.SetSearchMediaList(results)
                    )
                    galleryViewModel.setActiveSharedMedia(effect.mediaId)
                    withFrameNanos { }
                    onNavigateToDetail(
                        effect.mediaId, effect.initialSeekMs
                    )
                }


                SearchEffect.NavigateBack -> onNavigateBack()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onGridScrollStateChanged(false)
            viewModel.setEvent(SearchEvent.ExitSelectionMode)
        }
    }

    MaterialTheme(
        motionScheme = MotionScheme.expressive()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            ActiveSearchContent(
                animatedVisibilityScope = animatedVisibilityScope,
                state = state,
                onEvent = viewModel::setEvent,
                onNavigateBack = onNavigateBack,
                sharedTransitionScope = sharedTransitionScope,
                onScrollStateChanged = viewModel::onGridScrollStateChanged,
                activeSharedMediaId = activeSharedMediaId,
                onMediaAction = { action, media ->
                    galleryViewModel.setEvent(GalleryEvent.PerformMediaAction(action, media))
                    if (action == DetailAction.FAVOURITE) {
                        viewModel.setEvent(SearchEvent.ExitSelectionMode)
                    }
                }
            )
        }
    }
}

@Composable
private fun ActiveSearchContent(
    animatedVisibilityScope: AnimatedVisibilityScope,
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
    onNavigateBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    onScrollStateChanged: (Boolean) -> Unit,
    activeSharedMediaId: Long?,
    onMediaAction: (DetailAction, List<MediaAsset>) -> Unit
) {
    val cache = remember {
        LazyLayoutCacheWindow(
            aheadFraction = 0.25f, behindFraction = 0.10f
        )
    }
    val gridState = rememberLazyGridState(cacheWindow = cache)
    val canClear = state.query.isNotEmpty() || state.selectedClusterIds.isNotEmpty()
    val idle = state.query.isBlank() && state.selectedClusterIds.isEmpty()
    val displayedMedia =
        remember(state.rankedResults, state.groupedResults, state.isRelevanceOrdered) {
            if (state.isRelevanceOrdered) state.rankedResults
            else state.groupedResults.values.flatten()
        }
    val selectedMedia = remember(displayedMedia, state.selectedMediaIds) {
        displayedMedia.filter { it.id in state.selectedMediaIds }
    }
    val selectionActions = remember(selectedMedia) {
        listOfNotNull(
            DetailAction.SHARE,
            DetailAction.FAVOURITE,
            DetailAction.DELETE,
            if (selectedMedia.none { it.isVideo }) DetailAction.COPY else null
        )
    }
    val handleBack: () -> Unit = {
        onEvent(SearchEvent.ExitSelectionMode)
        onNavigateBack()
    }
    val colors = MaterialTheme.colorScheme
    val radius by animateDpAsState(
        targetValue = if (canClear) 18.dp else 28.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Search corners"
    )

    SearchBar(
        modifier = Modifier.fillMaxWidth(), expanded = true, onExpandedChange = {
            if (!it) handleBack()
        }, colors = SearchBarDefaults.colors(
            containerColor = colors.surface, dividerColor = Color.Transparent
        ), inputField = {
            SearchBarDefaults.InputField(
                query = state.query, onQueryChange = {
                    onEvent(SearchEvent.OnQueryChanged(it))
                }, onSearch = {}, expanded = true, onExpandedChange = {
                    if (!it) handleBack()
                }, modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .background(
                        color = colors.surfaceContainerHigh, shape = RoundedCornerShape(radius)
                    ), placeholder = {
                    Text(
                        text = "Search people, photos, videos, dates...",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }, leadingIcon = {
                    IconButton(
                        onClick = handleBack
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }, trailingIcon = {
                    if (canClear) {
                        IconButton(
                            onClick = {
                                onEvent(SearchEvent.ClearSearch)
                            }) {
                            Icon(
                                imageVector = Icons.Rounded.Close, contentDescription = "Clear"
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.primary
                        )
                    }
                })
        }) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding()
        ) {
            val limit = maxHeight * 0.46f

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = limit)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SearchFilters(
                        state = state, onEvent = onEvent
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.selectionMode,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        ContextualSelectionBar(
                            selectedCount = state.selectedMediaIds.size,
                            totalDisplayedCount = displayedMedia.size,
                            isRangeSelectionEnabled = state.isRangeSelectionEnabled,
                            rangeStartMediaId = state.rangeStartMediaId,
                            onSelectAllClick = { onEvent(SearchEvent.SelectAll) },
                            onClearSelectionClick = { onEvent(SearchEvent.ClearSelection) },
                            onToggleRangeSelection = { onEvent(SearchEvent.ToggleRangeSelection) }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.searchError != null) {
                        SearchMessage(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Search failed",
                            body = state.searchError,
                            error = true
                        )
                    } else {
                        UniversalMediaGrid(
                            groupedMedia = if (state.isRelevanceOrdered) {
                                persistentMapOf("results" to state.rankedResults)
                            } else {
                                state.groupedResults
                            },
                            currentViewMode = state.currentViewMode,
                            gridState = gridState,
                            selectionMode = state.selectionMode,
                            selectedMediaIds = state.selectedMediaIds,
                            onMediaClick = {
                                onEvent(SearchEvent.OnMediaClicked(it))
                            },
                            onToggleSelection = {
                                onEvent(SearchEvent.ToggleMediaSelection(it))
                            },
                            onEnterSelectionMode = {
                                onEvent(SearchEvent.EnterSelectionMode)
                            },
                            rangeStartMediaId = state.rangeStartMediaId,
                            activeSharedMediaId = activeSharedMediaId,
                            onViewModeChanged = {
                                onEvent(SearchEvent.ChangeViewMode(it))
                            },
                            sharedTransitionScope = sharedTransitionScope,
                            tabAnimatedVisibilityScope = animatedVisibilityScope,
                            albumAnimatedVisibilityScope = animatedVisibilityScope,
                            matchedTimestamps = state.matchedTimestamps,
                            onScrollStateChanged = onScrollStateChanged,
                            showGroupHeaders = !state.isRelevanceOrdered
                        )


                        if (state.displayState == SearchDisplayState.IDLE) {
                            SearchMessage(
                                icon = if (state.isSemanticActive) {
                                    Icons.Rounded.AutoAwesome
                                } else {
                                    Icons.Rounded.Search
                                }, title = "Search your library", body = when {
                                    state.isSemanticActive -> "Describe a scene, like “a blue umbrella in the mountains”."

                                    state.namedPeople.isNotEmpty() -> "Pick a person above or search by date, file name or folder."

                                    else -> "Try a date, file name or folder."
                                }
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.displayState == SearchDisplayState.EMPTY,
                            enter = fadeIn(
                                tween(
                                    durationMillis = 180, delayMillis = 400
                                )
                            ),
                            exit = fadeOut(tween(80))
                        ) {
                            SearchMessage(
                                icon = Icons.Rounded.SearchOff,
                                title = "No matches",
                                body = "Try fewer words or change your filters."
                            )
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isSearching,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        enter = fadeIn() + scaleIn(
                            initialScale = 0.85f
                        ),
                        exit = fadeOut()
                    ) {
                        ContainedLoadingIndicator(
                            modifier = Modifier
                                .size(48.dp)
                                .semantics {
                                    contentDescription = "Searching"
                                },
                            containerColor = colors.primaryContainer,
                            indicatorColor = colors.onPrimaryContainer
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.selectionMode,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp),
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 }
                    ) {
                        DetailFloatingBar(
                            isFavorite = false,
                            onActionClick = { action -> onMediaAction(action, selectedMedia) },
                            allowedActions = selectionActions
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFilters(
    state: SearchState, onEvent: (SearchEvent) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    if (state.isIndexing) {
        SearchNotice(
            icon = Icons.Rounded.Sync, text = "Updating search index..."
        ) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else if (state.indexingError != null) {
        SearchNotice(
            icon = Icons.Rounded.ErrorOutline, text = state.indexingError, error = true
        ) {
            TextButton(
                onClick = {
                    onEvent(SearchEvent.RetryIndexing)
                }) {
                Text(
                    text = "Retry", color = colors.onErrorContainer
                )
            }
        }
    }

    if (state.namedPeople.isNotEmpty()) {
        PeopleChipsRow(
            people = state.namedPeople,
            selectedIds = state.selectedClusterIds,
            showOnlyToggle = state.hasActivePeopleFilter,
            onlySelected = state.isExclusiveActive,
            onTogglePerson = {
                onEvent(SearchEvent.TogglePersonChip(it))
            },
            onToggleOnly = {
                onEvent(SearchEvent.ToggleExclusiveOnly)
            })
    }

    if (state.ambiguousMatches.isNotEmpty()) {
        HomonymDisambiguationSection(
            matches = state.ambiguousMatches,
            disambiguations = state.disambiguations,
            onSelect = { name, id ->
                onEvent(
                    SearchEvent.SelectDisambiguation(name, id)
                )
            })
    }

    if (state.hasActivePeopleFilter && state.unindexedPhotoCount > 0) {
        SearchNotice(
            icon = Icons.Rounded.Face,
            text = "${state.unindexedPhotoCount} items haven't been scanned for faces yet"
        )
    }

    val index = state.semanticIndexing

    if (state.isSemanticActive && index.total > 0 && index.pending > 0) {
        val progress = animateFloatAsState(
            targetValue = index.progressFraction,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "Smart Search progress"
        )

        SearchNotice(
            icon = Icons.Rounded.AutoAwesome,
            text = "Smart Search has read ${index.processed} of ${index.total} items."
        ) {
            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                trackColor = colors.surfaceContainerHighest
            )
        }
    }
}

@Composable
private fun SearchNotice(
    icon: ImageVector, text: String, error: Boolean = false, content: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (error) {
            colors.errorContainer
        } else {
            colors.surfaceContainerLow
        },
        contentColor = if (error) {
            colors.onErrorContainer
        } else {
            colors.onSurfaceVariant
        }
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 14.dp, vertical = 10.dp
            ), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (error) {
                        colors.onErrorContainer
                    } else {
                        colors.primary
                    }
                )
                Text(
                    text = text, style = MaterialTheme.typography.bodySmall
                )
            }
            content()
        }
    }
}

@Composable
private fun PeopleChipsRow(
    people: ImmutableList<PersonCluster>,
    selectedIds: ImmutableSet<Long>,
    showOnlyToggle: Boolean,
    onlySelected: Boolean,
    onTogglePerson: (Long) -> Unit,
    onToggleOnly: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically
    ) {
        if (showOnlyToggle) {
            Box(
                modifier = Modifier.padding(start = 12.dp)
            ) {
                SearchChip(
                    label = "Only", selected = onlySelected, onClick = onToggleOnly
                )
            }
        }
        LazyRow(
            modifier = Modifier.weight(1f), contentPadding = PaddingValues(
                start = if (showOnlyToggle) 8.dp else 12.dp, end = 12.dp
            ), horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = people, key = { it.id }) { person ->
                SearchChip(
                    label = person.name, selected = person.id in selectedIds, onClick = {
                        onTogglePerson(person.id)
                    }, person = person
                )
            }
        }
    }
}

@Composable
private fun HomonymDisambiguationSection(
    matches: ImmutableList<AmbiguousPersonMatch>,
    disambiguations: ImmutableMap<String, Long>,
    onSelect: (String, Long?) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (match in matches) {
            key(match.normalizedName) {
                val chosenId = disambiguations[match.normalizedName]

                Column(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(22.dp)
                        )
                        .padding(vertical = 8.dp)
                ) {
                    Text(
                        text = "Which ${match.displayName}?",
                        modifier = Modifier
                            .padding(
                                start = 14.dp, end = 14.dp, bottom = 4.dp
                            )
                            .semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    LazyRow(
                        contentPadding = PaddingValues(
                            horizontal = 10.dp
                        ), horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(
                            key = "all_${match.normalizedName}"
                        ) {
                            SearchChip(
                                label = "All", selected = chosenId == null, onClick = {
                                    onSelect(
                                        match.normalizedName, null
                                    )
                                })
                        }

                        items(
                            items = match.candidates, key = {
                                "${match.normalizedName}_${it.id}"
                            }) { person ->
                            SearchChip(
                                label = "${person.name} (${person.mediaCount})",
                                selected = chosenId == person.id,
                                onClick = {
                                    onSelect(
                                        match.normalizedName, person.id
                                    )
                                },
                                person = person
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchChip(
    label: String, selected: Boolean, onClick: () -> Unit, person: PersonCluster? = null
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    val radius by animateDpAsState(
        targetValue = if (selected) 14.dp else 24.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "Chip corners"
    )

    val fill by animateColorAsState(
        targetValue = if (selected) {
            colors.primaryContainer
        } else {
            colors.surfaceContainerHigh
        }, animationSpec = motion.fastEffectsSpec(), label = "Chip color"
    )

    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(radius),
        color = fill,
        contentColor = if (selected) {
            colors.onPrimaryContainer
        } else {
            colors.onSurface
        },
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (person == null) 16.dp else 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (person != null) {
                PersonChipAvatar(person)
            }

            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )

            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PersonChipAvatar(
    person: PersonCluster
) {
    val context = LocalContext.current

    val locator = remember(context) {
        FaceCropLocator(context.applicationContext)
    }

    val file = remember(
        person.coverMediaId, person.coverFaceIndex, person.coverEmbeddingId
    ) {
        val mediaId = person.coverMediaId
        val faceIndex = person.coverFaceIndex

        if (mediaId != null && faceIndex != null) {
            locator.existingCropFile(
                mediaId = mediaId, faceIndex = faceIndex, embeddingId = person.coverEmbeddingId
            )
        } else {
            null
        }
    }

    val avatar = Modifier
        .size(32.dp)
        .clip(CircleShape)

    if (file != null) {
        val request = remember(file.absolutePath) {
            ImageRequest.Builder(context).data(file).size(ThumbnailSizes.FACE_CROP_PX)
                .memoryCacheKey(
                    ThumbnailSizes.faceCacheKey(
                        file.absolutePath, ThumbnailSizes.FACE_CROP_PX
                    )
                ).crossfade(false).build()
        }

        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = avatar
        )
    } else {
        Box(
            modifier = avatar.background(
                MaterialTheme.colorScheme.secondaryContainer
            ), contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun SearchMessage(
    icon: ImageVector,
    title: String,
    body: String,
    error: Boolean = false,
    extra: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .background(
                    color = if (error) {
                        colors.errorContainer
                    } else {
                        colors.primaryContainer
                    }, shape = MaterialShapes.Cookie9Sided.toShape()
                ), contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(34.dp),
                tint = if (error) {
                    colors.onErrorContainer
                } else {
                    colors.onPrimaryContainer
                }
            )
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = colors.onSurface
        )

        Text(
            text = body, style = MaterialTheme.typography.bodyMedium, color = if (error) {
                colors.error
            } else {
                colors.onSurfaceVariant
            }, textAlign = TextAlign.Center
        )

        extra()
    }
}

@Composable
private fun IndexingOverlay(
    progress: Float
) {
    val animated = animateFloatAsState(
        targetValue = progress, animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow
        ), label = "IndexingProgressAnimation"
    )

    Box(
        modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center
    ) {
        SearchMessage(
            icon = Icons.Rounded.AutoAwesome,
            title = "Preparing Smart Search...",
            body = "Organizing your memories for lightning-fast results."
        ) {
            LinearWavyProgressIndicator(
                progress = { animated.value },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = "Indexing"
                    })
        }
    }
}