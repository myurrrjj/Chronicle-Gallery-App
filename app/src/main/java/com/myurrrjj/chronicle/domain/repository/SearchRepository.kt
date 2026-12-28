package com.myurrrjj.chronicle.domain.repository

import com.myurrrjj.chronicle.domain.model.MediaAsset
import kotlinx.coroutines.flow.Flow

const val SEARCH_INDEX_FORMAT_VERSION = 5


data class PeopleSearchRequest(
    val rawQuery: String = "",
    val residualText: String = "",
    val requiredGroups: List<Set<Long>> = emptyList(),
    val excludedClusterIds: Set<Long> = emptySet(),
    val exclusive: Boolean = false,
    val isSoftCommonWordMatch: Boolean = false
) {
    val hasPeopleFilter: Boolean
        get() = requiredGroups.isNotEmpty() || excludedClusterIds.isNotEmpty()
}

interface SearchRepository {
    suspend fun syncSearchIndex(
        mediaList: List<MediaAsset>, favouriteIds: Set<Long>
    ): Flow<Float>

    suspend fun searchMediaIds(query: String): List<Long>
    suspend fun searchMediaIds(request: PeopleSearchRequest): List<Long>
    suspend fun searchMedia(request: PeopleSearchRequest): List<SearchResultItem>
    fun observeIndexChanges(): Flow<Unit>
}

data class SearchResultItem(
    val mediaId: Long,
    val matchedTimestampMs: Long? = null
)