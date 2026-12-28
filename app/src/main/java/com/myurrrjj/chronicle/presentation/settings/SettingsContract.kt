package com.myurrrjj.chronicle.presentation.settings

import com.myurrrjj.chronicle.core.presentation.mvi.ViewEvent
import com.myurrrjj.chronicle.core.presentation.mvi.ViewSideEffect
import com.myurrrjj.chronicle.core.presentation.mvi.ViewState
import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.FaceIndexingOptions
import com.myurrrjj.chronicle.domain.model.FaceIndexingProgress
import com.myurrrjj.chronicle.domain.model.FaceIndexingSchedule
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.domain.model.SemanticIndexingProgress

data class SettingsState(
    val isLoading: Boolean = true,
    val appSettings: AppSettings = AppSettings(),
    val faceIndexing: FaceIndexingProgress = FaceIndexingProgress(),
    val showFaceIndexingSheet: Boolean = false,
    val modelDownload: ModelDownloadProgress = ModelDownloadProgress(),
    val semanticIndexing: SemanticIndexingProgress = SemanticIndexingProgress(),
    val showSemanticSheet: Boolean = false,
    val pendingSemanticStart: Boolean = false
) : ViewState

sealed class SettingsEvent : ViewEvent {
    data class ToggleAutoPlay(val isEnabled: Boolean) : SettingsEvent()
    data class ChangeVideoSeekSeconds(val seconds: Int) : SettingsEvent()

    data class ChangeDefaultViewMode(val viewMode: GalleryViewMode) : SettingsEvent()
    object CloseSettings : SettingsEvent()

    object OpenFaceIndexingSheet : SettingsEvent()
    object DismissFaceIndexingSheet : SettingsEvent()
    data class StartFaceIndexing(val options: FaceIndexingOptions) : SettingsEvent()
    data class ChangeFaceIndexingOptions(val options: FaceIndexingOptions) : SettingsEvent()
    object PauseFaceIndexing : SettingsEvent()
    object ResumeFaceIndexing : SettingsEvent()
    object ForceStopFaceIndexing : SettingsEvent()
    object ResetFaceIndexing : SettingsEvent()

    data class ToggleSemanticSearch(val isEnabled: Boolean) : SettingsEvent()
    object DismissSemanticSheet : SettingsEvent()
    object DownloadSemanticModel : SettingsEvent()
    data class ChangeSemanticWifiOnly(val wifiOnly: Boolean) : SettingsEvent()
    data class ChangeSemanticSchedule(val schedule: FaceIndexingSchedule) : SettingsEvent()
    object CancelModelDownload : SettingsEvent()
    object PauseSemanticIndexing : SettingsEvent()
    object ResumeSemanticIndexing : SettingsEvent()
    object ReindexSemantic : SettingsEvent()
    object DeleteSemanticData : SettingsEvent()
}

sealed class SettingsEffect : ViewSideEffect {
    object DismissSheet : SettingsEffect()
}