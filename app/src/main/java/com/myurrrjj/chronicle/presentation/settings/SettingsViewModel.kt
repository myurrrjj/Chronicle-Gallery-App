package com.myurrrjj.chronicle.presentation.settings

import androidx.lifecycle.viewModelScope
import com.myurrrjj.chronicle.core.presentation.mvi.BaseViewModel
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.model.IndexingProgress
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
        observeIndexing()
        observeModelDownload()
        observeHistory()
        observeSuperBoost()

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

            is SettingsEvent.TogglePauseOnLowBattery -> updateIndexing {
                it.copy(pauseOnLowBattery = event.isEnabled)
            }

            is SettingsEvent.TogglePauseOnLowStorage -> updateIndexing {
                it.copy(pauseOnLowStorage = event.isEnabled)
            }

            is SettingsEvent.ToggleBoostWhileCharging -> updateIndexing {
                it.copy(boostWhileCharging = event.isEnabled)
            }


            is SettingsEvent.ToggleSemanticSearch -> toggleSemanticSearch(event.isEnabled)


            SettingsEvent.DownloadSemanticModel -> {
                viewModelScope.launch {
                    settingsRepository.setSemanticSearchEnabled(true)
                    settingsRepository.setSemanticStartPending(true)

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


            SettingsEvent.CancelModelDownload -> {
                viewModelScope.launch {
                    settingsRepository.setSemanticSearchEnabled(false)
                    settingsRepository.setSemanticStartPending(false)
                    workOrchestrator.cancelModelDownload()
                }
            }

            is SettingsEvent.OpenSheet -> setState { copy(sheet = event.sheet) }
            SettingsEvent.DismissSheet -> setState { copy(sheet = SettingsSheet.NONE) }
            is SettingsEvent.StartSuperBoost -> {
                viewModelScope.launch {
                    workOrchestrator.startSuperBoost(event.pipelines)
                    setState { copy(sheet = SettingsSheet.NONE) }
                }
            }

            SettingsEvent.StopSuperBoost -> workOrchestrator.stopSuperBoost()

            SettingsEvent.ResetPeopleIndex -> {
                viewModelScope.launch { workOrchestrator.resetPeopleIndex() }
            }

            SettingsEvent.ReindexSmartSearch -> {
                viewModelScope.launch { workOrchestrator.reindexSmartSearch() }
            }

            SettingsEvent.DeleteSmartSearchData -> {
                viewModelScope.launch { workOrchestrator.deleteSmartSearchData() }
            }

            SettingsEvent.ClearHistory -> {
                viewModelScope.launch { workOrchestrator.clearHistory() }
            }


        }
    }

    private fun updateIndexing(transform: (IndexingPreferences) -> IndexingPreferences) {
        viewModelScope.launch {
            workOrchestrator.updateIndexingPreferences(transform(uiState.value.appSettings.indexing))
        }
    }

    private fun toggleSemanticSearch(enabled: Boolean) {
        viewModelScope.launch {
            if (!enabled) {
                settingsRepository.setSemanticSearchEnabled(false)
                workOrchestrator.ensurePeriodicIndexing()
                return@launch
            }
            if (uiState.value.modelDownload.status == ModelDownloadStatus.DOWNLOADED) {
                settingsRepository.setSemanticSearchEnabled(true)
                workOrchestrator.onSmartSearchEnabled()
            } else {
                settingsRepository.setSemanticSearchEnabled(true)
                settingsRepository.setSemanticStartPending(true)
                workOrchestrator.startModelDownload(
                    settingsRepository.settings.first().semanticDownloadWifiOnly
                )
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings.onStart {
                setState { copy(isLoading = true) }
            }.catch {
                setState { copy(isLoading = false) }
            }.collect { newSettings ->
                setState {
                    copy(
                        isLoading = false, appSettings = newSettings
                    )
                }
            }
        }
    }

    private fun observeIndexing() {
        viewModelScope.launch {
            workOrchestrator.indexing.collect { progressByPipeline ->
                setState {
                    copy(
                        people = progressByPipeline[IndexingPipeline.PEOPLE] ?: IndexingProgress(
                            pipeline = IndexingPipeline.PEOPLE
                        ),
                        smartSearch = progressByPipeline[IndexingPipeline.SMART_SEARCH]
                            ?: IndexingProgress(pipeline = IndexingPipeline.SMART_SEARCH)
                    )
                }
            }
        }
    }

    private fun observeModelDownload() {
        viewModelScope.launch {
            workOrchestrator.modelDownloadProgress.collect { progress ->
                setState { copy(modelDownload = progress) }
            }
        }
    }

    private fun observeHistory() {
        viewModelScope.launch {
            workOrchestrator.history.collect { runs ->
                setState { copy(history = runs) }
            }
        }
    }

    private fun observeSuperBoost() {
        viewModelScope.launch {
            workOrchestrator.superBoost.collect { pipelines ->
                setState { copy(superBoost = pipelines) }
            }
        }
    }

}