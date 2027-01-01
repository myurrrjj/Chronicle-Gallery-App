package com.myurrrjj.chronicle.presentation.settings

import com.myurrrjj.chronicle.core.presentation.mvi.ViewEvent
import com.myurrrjj.chronicle.core.presentation.mvi.ViewSideEffect
import com.myurrrjj.chronicle.core.presentation.mvi.ViewState
import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingRun
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress


enum class SettingsSheet {
    NONE, HOW_IT_WORKS, HISTORY, SUPER_BOOST
}

data class SettingsState(
    val isLoading: Boolean = true,
    val appSettings: AppSettings = AppSettings(),
    val people: IndexingProgress = IndexingProgress(pipeline = IndexingPipeline.PEOPLE),
    val smartSearch: IndexingProgress = IndexingProgress(pipeline = IndexingPipeline.SMART_SEARCH),
    val modelDownload: ModelDownloadProgress = ModelDownloadProgress(),
    val superBoost: Set<IndexingPipeline> = emptySet(),
    val history: List<IndexingRun> = emptyList(),
    val sheet: SettingsSheet = SettingsSheet.NONE
) : ViewState

sealed class SettingsEvent : ViewEvent {
    data class ToggleAutoPlay(val isEnabled: Boolean) : SettingsEvent()
    data class ChangeVideoSeekSeconds(val seconds: Int) : SettingsEvent()
    data class ChangeDefaultViewMode(val viewMode: GalleryViewMode) : SettingsEvent()
    object CloseSettings : SettingsEvent()

    data class TogglePauseOnLowBattery(val isEnabled: Boolean) : SettingsEvent()
    data class TogglePauseOnLowStorage(val isEnabled: Boolean) : SettingsEvent()
    data class ToggleBoostWhileCharging(val isEnabled: Boolean) : SettingsEvent()

    data class ToggleSemanticSearch(val isEnabled: Boolean) : SettingsEvent()
    object DownloadSemanticModel : SettingsEvent()
    object CancelModelDownload : SettingsEvent()
    data class ChangeSemanticWifiOnly(val wifiOnly: Boolean) : SettingsEvent()

    data class OpenSheet(val sheet: SettingsSheet) : SettingsEvent()
    object DismissSheet : SettingsEvent()

    data class StartSuperBoost(val pipelines: Set<IndexingPipeline>) : SettingsEvent()
    object StopSuperBoost : SettingsEvent()

    object ResetPeopleIndex : SettingsEvent()
    object ReindexSmartSearch : SettingsEvent()
    object DeleteSmartSearchData : SettingsEvent()
    object ClearHistory : SettingsEvent()

}

sealed class SettingsEffect : ViewSideEffect {
    object DismissSheet : SettingsEffect()
}