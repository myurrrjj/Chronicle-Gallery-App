package com.myurrrjj.chronicle.data.repository

import android.content.Context
import com.myurrrjj.chronicle.domain.model.IndexingRun
import com.myurrrjj.chronicle.domain.repository.IndexingHistoryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IndexingHistoryRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : IndexingHistoryRepository {

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val file = File(context.filesDir, FILE_NAME)
    private val state = MutableStateFlow<List<IndexingRun>>(emptyList())
    private var loaded = false

    override val runs: Flow<List<IndexingRun>> = state.asStateFlow()

    override suspend fun record(run: IndexingRun) {
        mutex.withLock {
            val current = loadLocked()
            persistLocked((listOf(run) + current).take(MAX_RUNS))
        }
    }

    override suspend fun clear() {
        mutex.withLock {
            loaded = true
            state.value = emptyList()
            withContext(Dispatchers.IO) { runCatching { file.delete() } }
        }
    }

    private suspend fun loadLocked(): List<IndexingRun> {
        if (loaded) return state.value
        val restored = withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists()) return@runCatching emptyList()
                file.readLines().filter { it.isNotBlank() }.mapNotNull { line ->
                    runCatching {
                        json.decodeFromString(
                            IndexingRun.serializer(),
                            line
                        )
                    }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }
        loaded = true
        state.value = restored
        return restored
    }

    private suspend fun persistLocked(runs: List<IndexingRun>) {
        state.value = runs
        withContext(Dispatchers.IO) {
            runCatching {
                val temp = File(context.filesDir, "$FILE_NAME.tmp")
                temp.writeText(runs.joinToString("\n") {
                    json.encodeToString(
                        IndexingRun.serializer(),
                        it
                    )
                })
                if (file.exists()) file.delete()
                temp.renameTo(file)
            }
        }
    }

    private companion object {
        const val FILE_NAME = "indexing_history.jsonl"
        const val MAX_RUNS = 60
    }
}