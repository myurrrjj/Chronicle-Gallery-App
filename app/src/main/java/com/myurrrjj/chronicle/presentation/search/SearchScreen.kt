package com.myurrrjj.chronicle.presentation.search

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.myurrrjj.chronicle.domain.model.PersonCluster
import com.myurrrjj.chronicle.presentation.gallery.GalleryViewModel
import com.myurrrjj.chronicle.presentation.gallery.components.UniversalMediaGrid
import com.myurrrjj.chronicle.presentation.gallery.contract.GalleryEvent
import com.myurrrjj.chronicle.presentation.search.contract.SearchEffect
import com.myurrrjj.chronicle.presentation.search.contract.SearchEvent
import com.myurrrjj.chronicle.presentation.search.contract.SearchState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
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

    LaunchedEffect(galleryViewModel, viewModel) {
        galleryViewModel.uiState.map {
            if (it.configState.hasPermission) {
                it.contentState.masterMediaList
            } else {
                emptyList()
            }
        }.distinctUntilChanged().collect { media ->
            viewModel.updateMedia(media)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is SearchEffect.NavigateToDetail -> {
                    val flatResults = viewModel.uiState.value.groupedResults.values.flatten()
                    galleryViewModel.setEvent(GalleryEvent.SetSearchMediaList(flatResults))
                    onNavigateToDetail(effect.mediaId, effect.initialSeekMs)
                }

                SearchEffect.NavigateBack -> onNavigateBack()
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.onGridScrollStateChanged(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ActiveSearchContent(
            animatedVisibilityScope = animatedVisibilityScope,
            state = state,
            sharedTransitionScope = sharedTransitionScope,
            onEvent = viewModel::setEvent,
            onNavigateBack = onNavigateBack,
            onScrollStateChanged = viewModel::onGridScrollStateChanged
        )
    }
}

@Composable
private fun IndexingOverlay(progress: Float) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress, animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow
        ), label = "IndexingProgressAnimation"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Indexing",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Preparing Smart Search...",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Organizing your memories for lightning-fast results.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp)
        )

        Spacer(modifier = Modifier.height(32.dp))

        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(8.dp)
                .clip(RoundedCornerShape(100)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ActiveSearchContent(
    animatedVisibilityScope: AnimatedVisibilityScope,
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
    onNavigateBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    onScrollStateChanged: (Boolean) -> Unit
) {
    val gridCacheWindow = remember {
        LazyLayoutCacheWindow(aheadFraction = 0.25f, behindFraction = 0.10f)
    }
    val gridState = rememberLazyGridState(cacheWindow = gridCacheWindow)
    val canClear = state.query.isNotEmpty() || state.selectedClusterIds.isNotEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = state.query,
                    onQueryChange = { onEvent(SearchEvent.OnQueryChanged(it)) },
                    onSearch = { },
                    expanded = true,
                    onExpandedChange = { if (!it) onNavigateBack() },
                    placeholder = { Text("Search people, photos, videos, dates...") },
                    leadingIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    trailingIcon = {
                        if (canClear) {
                            IconButton(onClick = { onEvent(SearchEvent.ClearSearch) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear"
                                )
                            }
                        }
                    }
                )
            },
            expanded = true,
            onExpandedChange = { if (!it) onNavigateBack() },
            colors = SearchBarDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {

                if (state.isIndexing) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Updating search index...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 16.dp, vertical = 8.dp
                        )
                    )
                } else if (state.indexingError != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.indexingError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )

                        TextButton(
                            onClick = {
                                onEvent(SearchEvent.RetryIndexing)
                            }) {
                            Text("Retry")
                        }
                    }
                }

                if (state.namedPeople.isNotEmpty()) {
                    PeopleChipsRow(
                        people = state.namedPeople,
                        selectedIds = state.selectedClusterIds,
                        showOnlyToggle = state.hasActivePeopleFilter,
                        onlySelected = state.isExclusiveActive,
                        onTogglePerson = { onEvent(SearchEvent.TogglePersonChip(it)) },
                        onToggleOnly = { onEvent(SearchEvent.ToggleExclusiveOnly) })
                }

                if (state.ambiguousMatches.isNotEmpty()) {
                    HomonymDisambiguationSection(
                        matches = state.ambiguousMatches,
                        disambiguations = state.disambiguations,
                        onSelect = { name, id ->
                            onEvent(SearchEvent.SelectDisambiguation(name, id))
                        })
                }

                if (state.hasActivePeopleFilter && state.unindexedPhotoCount > 0) {
                    Text(
                        text = "${state.unindexedPhotoCount} items haven't been scanned for faces yet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                if (state.isSemanticActive &&
                    state.semanticIndexing.total > 0 &&
                    state.semanticIndexing.pending > 0
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Smart Search has read ${state.semanticIndexing.processed} of ${state.semanticIndexing.total} items.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { state.semanticIndexing.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(100))
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (state.searchError != null) {
                        Text(
                            text = state.searchError,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp)
                        )
                    } else {
                        UniversalMediaGrid(
                            groupedMedia = state.groupedResults,
                            currentViewMode = state.currentViewMode,
                            gridState = gridState,
                            selectionMode = false,
                            selectedMediaIds = persistentSetOf(),
                            onMediaClick = {
                                onEvent(SearchEvent.OnMediaClicked(it))
                            },
                            onToggleSelection = {},
                            onEnterSelectionMode = {},
                            onViewModeChanged = {
                                onEvent(SearchEvent.ChangeViewMode(it))
                            },
                            sharedTransitionScope = sharedTransitionScope,
                            tabAnimatedVisibilityScope = animatedVisibilityScope,
                            albumAnimatedVisibilityScope = animatedVisibilityScope,
                            matchedTimestamps = state.matchedTimestamps,
                            onScrollStateChanged = onScrollStateChanged,

                            )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isSearching,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 32.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp), strokeWidth = 3.dp
                        )
                    }
                }
            }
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
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (showOnlyToggle) {
            item(key = "only_toggle") {
                FilterChip(
                    selected = onlySelected,
                    onClick = onToggleOnly,
                    label = { Text("Only") },
                    leadingIcon = if (onlySelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null)
            }
        }

        items(
            items = people, key = { it.id }) { person ->
            val selected = person.id in selectedIds
            FilterChip(selected = selected, onClick = { onTogglePerson(person.id) }, label = {
                Text(
                    text = person.name, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }, leadingIcon = {
                PersonChipAvatar(person = person)
            })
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        for (match in matches) {
            val chosenId = disambiguations[match.normalizedName]
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "label_${match.normalizedName}") {
                    Text(
                        text = "Which ${match.displayName}?",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                item(key = "all_${match.normalizedName}") {
                    FilterChip(
                        selected = chosenId == null,
                        onClick = { onSelect(match.normalizedName, null) },
                        label = { Text("All") })
                }

                items(
                    items = match.candidates,
                    key = { "${match.normalizedName}_${it.id}" }) { candidate ->
                    FilterChip(
                        selected = chosenId == candidate.id,
                        onClick = { onSelect(match.normalizedName, candidate.id) },
                        label = { Text("${candidate.name} (${candidate.mediaCount})") },
                        leadingIcon = { PersonChipAvatar(person = candidate) })
                }
            }
        }
    }
}

@Composable
private fun PersonChipAvatar(person: PersonCluster) {
    val context = LocalContext.current
    val faceCropLocator = remember(context) {
        FaceCropLocator(context.applicationContext)
    }
    val cropFile = remember(person.coverMediaId, person.coverFaceIndex, person.coverEmbeddingId) {
        val mediaId = person.coverMediaId
        val faceIndex = person.coverFaceIndex
        if (mediaId != null && faceIndex != null) {
            faceCropLocator.existingCropFile(
                mediaId = mediaId, faceIndex = faceIndex, embeddingId = person.coverEmbeddingId
            )
        } else {
            null
        }
    }

    if (cropFile != null) {
        val request = remember(cropFile.absolutePath) {
            ImageRequest.Builder(context).data(cropFile).size(ThumbnailSizes.FACE_CROP_PX)
                .memoryCacheKey(
                    ThumbnailSizes.faceCacheKey(
                        cropFile.absolutePath, ThumbnailSizes.FACE_CROP_PX
                    )
                ).crossfade(false).build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}