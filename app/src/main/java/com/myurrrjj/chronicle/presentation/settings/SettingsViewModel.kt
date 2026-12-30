package com.myurrrjj.chronicle.presentation.settings

import androidx.lifecycle.viewModelScope
import com.myurrrjj.chronicle.core.presentation.mvi.BaseViewModel
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator
import com.myurrrjj.chronicle.domain.model.ModelDownloadStatus
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val workOrchestrator: GalleryWorkOrchestrator
) : BaseViewModel<SettingsEvent, SettingsState, SettingsEffect>() {

    init {
        observeSettings()
        observeFaceIndexing()
        observeModelDownload()
        observeSemanticIndexing()
    }

    override fun createInitialState(): SettingsState = SettingsState()

    override fun handleEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.ToggleAutoPlay -> {
                viewModelScope.launch {
                    settingsRepository.updateAutoPlayVideos(event.isEnabled)
                }
            }

            is SettingsEvent.ChangeVideoSeekSeconds -> {
                viewModelScope.launch {
                    settingsRepository.updateVideoSeekSeconds(event.seconds)
                }
            }

            is SettingsEvent.ChangeDefaultViewMode -> {
                viewModelScope.launch {
                    settingsRepository.updateDefaultGalleryViewMode(event.viewMode)
                }
            }

            SettingsEvent.CloseSettings -> {
                setEffect { SettingsEffect.DismissSheet }
            }

            SettingsEvent.OpenFaceIndexingSheet -> {
                setState { copy(showFaceIndexingSheet = true) }
            }

            SettingsEvent.DismissFaceIndexingSheet -> {
                setState { copy(showFaceIndexingSheet = false) }
            }

            is SettingsEvent.StartFaceIndexing -> {
                setState { copy(showFaceIndexingSheet = false) }
                viewModelScope.launch {
                    workOrchestrator.startFaceIndexing(event.options)
                }
            }

            is SettingsEvent.ChangeFaceIndexingOptions -> {
                viewModelScope.launch {
                    workOrchestrator.updateFaceIndexingOptions(event.options)
                }
            }

            SettingsEvent.PauseFaceIndexing -> {
                viewModelScope.launch { workOrchestrator.pauseFaceIndexing() }
            }

            SettingsEvent.ResumeFaceIndexing -> {
                viewModelScope.launch { workOrchestrator.resumeFaceIndexing() }
            }

            SettingsEvent.ForceStopFaceIndexing -> {
                viewModelScope.launch { workOrchestrator.forceStopFaceIndexing() }
            }

            SettingsEvent.ResetFaceIndexing -> {
                viewModelScope.launch { workOrchestrator.resetFaceIndexing() }
            }

            is SettingsEvent.ToggleSemanticSearch -> {
                if (!event.isEnabled) {
                    viewModelScope.launch {
                        settingsRepository.setSemanticSearchEnabled(false)
                        workOrchestrator.pauseSemanticIndexing()
                    }
                } else if (uiState.value.modelDownload.status == ModelDownloadStatus.DOWNLOADED) {
                    viewModelScope.launch {
                        settingsRepository.setSemanticSearchEnabled(true)
                        workOrchestrator.startSemanticIndexing()
                    }
                } else {
                    setState { copy(showSemanticSheet = true) }
                }
            }

            SettingsEvent.DismissSemanticSheet -> {
                setState { copy(showSemanticSheet = false) }
            }

            SettingsEvent.DownloadSemanticModel -> {
                setState { copy(showSemanticSheet = false, pendingSemanticStart = true) }
                viewModelScope.launch {
                    settingsRepository.setSemanticSearchEnabled(true)
                    workOrchestrator.startModelDownload(
                        settingsRepository.settings.first().semanticDownloadWifiOnly
                    )
                }
            }

            is SettingsEvent.ChangeSemanticWifiOnly -> {
                viewModelScope.launch {
                    settingsRepository.setSemanticDownloadWifiOnly(event.wifiOnly)
                }
            }

            is SettingsEvent.ToggleBoostCpuWhileCharging -> {
                viewModelScope.launch {
                    settingsRepository.setBoostCpuWhileCharging(event.isEnabled)
                }
            }


            SettingsEvent.CancelModelDownload -> {
                workOrchestrator.cancelModelDownload()
            }

            SettingsEvent.PauseSemanticIndexing -> {
                viewModelScope.launch { workOrchestrator.pauseSemanticIndexing() }
            }

            SettingsEvent.ResumeSemanticIndexing -> {
                viewModelScope.launch { workOrchestrator.resumeSemanticIndexing() }
            }

            SettingsEvent.ReindexSemantic -> {
                viewModelScope.launch {
                    workOrchestrator.resetSemanticIndexing()
                    workOrchestrator.startSemanticIndexing()
                }
            }

            SettingsEvent.DeleteSemanticData -> {
                setState { copy(pendingSemanticStart = false) }
                viewModelScope.launch {
                    settingsRepository.setSemanticSearchEnabled(false)
                    workOrchestrator.deleteSemanticModelAndIndex()
                }
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings
                .onStart {
                    setState { copy(isLoading = true) }
                }
                .catch {
                    setState { copy(isLoading = false) }
                }
                .collect { newSettings ->
                    setState {
                        copy(
                            isLoading = false,
                            appSettings = newSettings
                        )
                    }
                }
        }
    }

    private fun observeFaceIndexing() {
        viewModelScope.launch {
            workOrchestrator.faceProgress.collect { progress ->
                setState { copy(faceIndexing = progress) }
            }
        }
    }

    private fun observeModelDownload() {
        viewModelScope.launch {
            workOrchestrator.modelDownloadProgress.collect { progress ->
                val startIndexing = progress.status == ModelDownloadStatus.DOWNLOADED &&
                        uiState.value.pendingSemanticStart

                setState {
                    copy(
                        modelDownload = progress,
                        pendingSemanticStart = if (startIndexing) false else pendingSemanticStart
                    )
                }

                if (startIndexing) {
                    workOrchestrator.startSemanticIndexing()
                }
            }
        }
    }

    private fun observeSemanticIndexing() {
        viewModelScope.launch {
            workOrchestrator.semanticProgress.collect { progress ->
                setState { copy(semanticIndexing = progress) }
            }
        }
    }
}