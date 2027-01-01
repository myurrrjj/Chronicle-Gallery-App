package com.myurrrjj.chronicle.domain.repository

import com.myurrrjj.chronicle.domain.model.IndexingRun
import kotlinx.coroutines.flow.Flow

interface IndexingHistoryRepository {
    val runs: Flow<List<IndexingRun>>
    suspend fun record(run: IndexingRun)
    suspend fun clear()
}