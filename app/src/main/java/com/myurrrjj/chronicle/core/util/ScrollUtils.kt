package com.myurrrjj.chronicle.core.util

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember

@Composable
fun rememberScrollingUp(gridState: LazyGridState): State<Boolean> {
    return remember(gridState) {
        derivedStateOf {
            !gridState.isScrollInProgress || !gridState.lastScrolledForward || !gridState.canScrollBackward
        }
    }
}
