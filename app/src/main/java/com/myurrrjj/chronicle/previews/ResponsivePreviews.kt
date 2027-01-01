package com.myurrrjj.chronicle.previews

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewFontScale
import com.myurrrjj.chronicle.core.presentation.indexing.PeopleIndexingBanner
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.model.IndexingProgress
import com.myurrrjj.chronicle.domain.model.IndexingState
import com.myurrrjj.chronicle.domain.model.ModelDownloadProgress
import com.myurrrjj.chronicle.presentation.settings.indexing.IndexingSection

private fun runningPeople() = IndexingProgress(
    pipeline = IndexingPipeline.PEOPLE,
    state = IndexingState.RUNNING,
    processed = 120,
    total = 400,
    facesFound = 87,
    currentItem = "IMG_2031.jpg"
)

@Preview(name = "Banner 320dp @200%", widthDp = 320, fontScale = 2f)
@PreviewFontScale
@Composable
private fun PeopleIndexingBannerPreview() {
    MaterialTheme {
        PeopleIndexingBanner(
            progress = runningPeople(),
            onIndexNow = {},
            onStop = {}
        )
    }
}

@Preview(name = "Indexing 360x800 @100%", widthDp = 360, heightDp = 800, fontScale = 1f)
@Preview(name = "Indexing 360x800 @200%", widthDp = 360, heightDp = 800, fontScale = 2f)
@Composable
private fun IndexingSectionPreview() {
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            IndexingSection(
                people = runningPeople(),
                smartSearch = IndexingProgress(
                    pipeline = IndexingPipeline.SMART_SEARCH,
                    state = IndexingState.WAITING,
                    processed = 1240,
                    total = 1842,
                    message = "Will continue in the next quiet run"
                ),
                modelDownload = ModelDownloadProgress(),
                semanticSearchEnabled = true,
                wifiOnly = true,
                preferences = IndexingPreferences(),
                superBoost = emptySet(),
                onToggleSemanticSearch = {},
                onDownloadModel = {},
                onCancelDownload = {},
                onWifiOnlyChange = {},
                onPauseOnLowBatteryChange = {},
                onPauseOnLowStorageChange = {},
                onBoostWhileChargingChange = {},
                onOpenSuperBoost = {},
                onStopSuperBoost = {},
                onOpenHowItWorks = {},
                onOpenHistory = {},
                onResetPeople = {},
                onReindexSmartSearch = {},
                onDeleteSmartSearch = {}
            )
        }
    }
}