package com.myurrrjj.chronicle.presentation.settings

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myurrrjj.chronicle.core.presentation.components.bouncyClick
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.presentation.settings.indexing.IndexingHistorySheet
import com.myurrrjj.chronicle.presentation.settings.indexing.IndexingHowItWorksSheet
import com.myurrrjj.chronicle.presentation.settings.indexing.IndexingSection
import com.myurrrjj.chronicle.presentation.settings.indexing.SuperBoostSheet

sealed interface SettingItem {
    val title: String
    val icon: ImageVector
    val subtitle: String?

    data class Toggle(
        override val title: String,
        override val icon: ImageVector,
        override val subtitle: String? = null,
        val isChecked: Boolean,
        val onToggle: (Boolean) -> Unit
    ) : SettingItem

    data class SegmentedOptions<T>(
        override val title: String,
        override val icon: ImageVector,
        override val subtitle: String? = null,
        val options: List<T>,
        val selectedOption: T,
        val onOptionSelected: (T) -> Unit,
        val optionLabel: (T) -> String
    ) : SettingItem
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    onOpenFaceLab: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val activity = LocalActivity.current
    val superBoostActive = state.superBoost.isNotEmpty()
    DisposableEffect(superBoostActive) {
        val window = activity?.window
        if (superBoostActive) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.setEvent(SettingsEvent.StopSuperBoost)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val (autoPlay, seekDuration, galleryMode) = remember(state.appSettings) {
        Triple(
            SettingItem.Toggle(
                title = "Auto-Play Videos",
                subtitle = "Play videos automatically when swiping through the gallery",
                icon = Icons.Rounded.PlayCircle,
                isChecked = state.appSettings.autoPlayVideo,
                onToggle = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.setEvent(SettingsEvent.ToggleAutoPlay(enabled))
                }),
            SettingItem.SegmentedOptions(
                title = "Video Seek Duration",
                subtitle = "Seconds skipped when tapping seek buttons in the video player",
                icon = Icons.Rounded.FastForward,
                options = listOf(5, 10, 15, 30),
                selectedOption = state.appSettings.videoSeekSeconds,
                onOptionSelected = { seconds ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.setEvent(SettingsEvent.ChangeVideoSeekSeconds(seconds))
                },
                optionLabel = { "${it}s" }
            ),
            SettingItem.SegmentedOptions(
                title = "Default View Mode",
                subtitle = "Choose how your gallery grid looks when the app opens",
                icon = Icons.Rounded.ViewDay,
                options = GalleryViewMode.entries,
                selectedOption = state.appSettings.defaultGalleryViewMode,
                onOptionSelected = { mode ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.setEvent(SettingsEvent.ChangeDefaultViewMode(mode))
                },
                optionLabel = {
                    it.name.lowercase().replaceFirstChar { char -> char.uppercase() }
                })
        )
    }

    MaterialTheme(motionScheme = MotionScheme.expressive()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }, navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }, colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }, containerColor = MaterialTheme.colorScheme.surface
        ) { paddingValues ->
            AnimatedContent(
                targetState = state.isLoading,
                label = "SettingsContent",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) { isLoading ->
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Box(Modifier.fillMaxSize()) {
                        LazyColumn(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .widthIn(max = 680.dp)
                                .fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 32.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            item(key = "indexing") {
                                IndexingSection(
                                    people = state.people,
                                    smartSearch = state.smartSearch,
                                    modelDownload = state.modelDownload,
                                    semanticSearchEnabled = state.appSettings.semanticSearchEnabled,
                                    wifiOnly = state.appSettings.semanticDownloadWifiOnly,
                                    preferences = state.appSettings.indexing,
                                    superBoost = state.superBoost,
                                    onToggleSemanticSearch = {
                                        viewModel.setEvent(SettingsEvent.ToggleSemanticSearch(it))
                                    },
                                    onDownloadModel = {
                                        viewModel.setEvent(SettingsEvent.DownloadSemanticModel)
                                    },
                                    onCancelDownload = {
                                        viewModel.setEvent(SettingsEvent.CancelModelDownload)
                                    },
                                    onWifiOnlyChange = {
                                        viewModel.setEvent(SettingsEvent.ChangeSemanticWifiOnly(it))
                                    },
                                    onPauseOnLowBatteryChange = {
                                        viewModel.setEvent(SettingsEvent.TogglePauseOnLowBattery(it))
                                    },
                                    onPauseOnLowStorageChange = {
                                        viewModel.setEvent(SettingsEvent.TogglePauseOnLowStorage(it))
                                    },
                                    onBoostWhileChargingChange = {
                                        viewModel.setEvent(SettingsEvent.ToggleBoostWhileCharging(it))
                                    },
                                    onOpenSuperBoost = {
                                        viewModel.setEvent(SettingsEvent.OpenSheet(SettingsSheet.SUPER_BOOST))
                                    },
                                    onStopSuperBoost = {
                                        viewModel.setEvent(SettingsEvent.StopSuperBoost)
                                    },
                                    onOpenHowItWorks = {
                                        viewModel.setEvent(SettingsEvent.OpenSheet(SettingsSheet.HOW_IT_WORKS))
                                    },
                                    onOpenHistory = {
                                        viewModel.setEvent(SettingsEvent.OpenSheet(SettingsSheet.HISTORY))
                                    },
                                    onResetPeople = {
                                        viewModel.setEvent(SettingsEvent.ResetPeopleIndex)
                                    },
                                    onReindexSmartSearch = {
                                        viewModel.setEvent(SettingsEvent.ReindexSmartSearch)
                                    },
                                    onDeleteSmartSearch = {
                                        viewModel.setEvent(SettingsEvent.DeleteSmartSearchData)
                                    }
                                )
                            }
                            item(key = "playback") {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    SettingsGroupTitle("Video playback")
                                    SettingsToggleCard(autoPlay)
                                    SettingsSegmentedCard(seekDuration, first = false)
                                }
                            }
                            item(key = "gallery") {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    SettingsGroupTitle("Gallery")
                                    SettingsSegmentedCard(galleryMode, first = true)
                                }
                            }
                            item(key = "legal_footer") { LegalFooter() }
                        }
                    }
                }
            }
        }

        when (state.sheet) {
            SettingsSheet.HOW_IT_WORKS -> IndexingHowItWorksSheet(
                onDismiss = { viewModel.setEvent(SettingsEvent.DismissSheet) }
            )

            SettingsSheet.HISTORY -> IndexingHistorySheet(
                runs = state.history,
                onClear = { viewModel.setEvent(SettingsEvent.ClearHistory) },
                onDismiss = { viewModel.setEvent(SettingsEvent.DismissSheet) }
            )

            SettingsSheet.SUPER_BOOST -> SuperBoostSheet(
                people = state.people,
                smartSearch = state.smartSearch,
                smartSearchReady = state.appSettings.semanticSearchEnabled &&
                        state.modelDownload.status == ModelDownloadStatus.DOWNLOADED,
                running = state.superBoost,
                onStart = { viewModel.setEvent(SettingsEvent.StartSuperBoost(it)) },
                onStop = { viewModel.setEvent(SettingsEvent.StopSuperBoost) },
                onDismiss = { viewModel.setEvent(SettingsEvent.DismissSheet) }
            )

            SettingsSheet.NONE -> Unit
        }
    }
}

internal fun settingsRowShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 24.dp else 5.dp
    val bottom = if (last) 24.dp else 5.dp
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom
    )
}

@Composable
internal fun SettingsGroupTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier
            .padding(start = 12.dp, bottom = 6.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
internal fun SettingsBadge(
    icon: ImageVector,
    active: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val colors = MaterialTheme.colorScheme
    val radius by animateDpAsState(
        if (active) 14.dp else 20.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Badge corners"
    )
    val fill by animateColorAsState(
        if (active) container else colors.surfaceContainerHighest,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Badge color"
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(fill, RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) content else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
internal fun SettingsLink(
    icon: ImageVector,
    title: String,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(settingsRowShape(first, last))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .bouncyClick(onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingLabel(
    item: SettingItem,
    active: Boolean = true,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsBadge(item.icon, active)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            item.subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing()
    }
}

@Composable
private fun SettingsToggleCard(item: SettingItem.Toggle) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(settingsRowShape(first = true, last = false))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .toggleable(value = item.isChecked, role = Role.Switch, onValueChange = item.onToggle)
            .padding(16.dp)
    ) {
        SettingLabel(item, active = item.isChecked) {
            Switch(checked = item.isChecked, onCheckedChange = null)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> SettingsSegmentedCard(item: SettingItem.SegmentedOptions<T>, first: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainer,
                settingsRowShape(first, last = true)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SettingLabel(item)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Keep short seek labels on one line and balance rows as text grows.
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val minimum =
                if (item.options.all { item.optionLabel(it).length <= 3 }) 56.dp else 80.dp
            val capacity = (maxWidth / (minimum * fontScale)).toInt().coerceIn(1, item.options.size)
            val rows = (item.options.size + capacity - 1) / capacity
            val columns = (item.options.size + rows - 1) / rows
            Column(
                Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item.options.chunked(columns).forEach { options ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        options.forEachIndexed { index, option ->
                            val isSelected = item.selectedOption == option
                            ToggleButton(
                                checked = isSelected,
                                onCheckedChange = { item.onOptionSelected(option) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        role = Role.RadioButton
                                        selected = isSelected
                                    },
                                shapes = when {
                                    options.size == 1 -> ToggleButtonDefaults.shapes()
                                    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                colors = ToggleButtonDefaults.toggleButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                                    checkedContentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    item.optionLabel(option),
                                    textAlign = TextAlign.Center,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val PRIVACY_POLICY_URL = "https://myurrrjj.github.io/chronicle-privacy/"
private const val DATA_DELETION_URL =
    "https://myurrrjj.github.io/chronicle-privacy/data-deletion.html"

@Suppress("DEPRECATION")
@Composable
private fun LegalFooter() {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SettingsGroupTitle("Privacy & data")
        SettingsLink(Icons.Rounded.Lock, "Privacy Policy", first = true, last = false) {
            uriHandler.openUri(PRIVACY_POLICY_URL)
        }
        SettingsLink(Icons.Rounded.Delete, "Delete my data", first = false, last = true) {
            uriHandler.openUri(DATA_DELETION_URL)
        }
        Text(
            text = if (versionName != null) "Chronicle · v$versionName" else "Chronicle",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}