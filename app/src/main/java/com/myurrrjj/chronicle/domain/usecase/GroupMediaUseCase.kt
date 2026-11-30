package com.myurrrjj.chronicle.domain.usecase

import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.MediaAsset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import java.time.ZoneId
import javax.inject.Inject

typealias MediaGroups = ImmutableMap<String, ImmutableList<MediaAsset>>

typealias MediaGroupsByMode = ImmutableMap<GalleryViewMode, MediaGroups>

class GroupMediaUseCase @Inject constructor() {

    operator fun invoke(
        mediaList: List<MediaAsset>, viewMode: GalleryViewMode
    ): MediaGroups {
        return group(mediaList, viewMode, ZoneId.systemDefault())
    }

    fun groupAll(
        mediaList: List<MediaAsset>
    ): MediaGroupsByMode {
        val zoneId = ZoneId.systemDefault()

        return GalleryViewMode.entries.associateWith { mode ->
            group(mediaList, mode, zoneId)
        }.toImmutableMap()
    }

    private fun group(
        mediaList: List<MediaAsset>, viewMode: GalleryViewMode, zoneId: ZoneId
    ): MediaGroups {
        return mediaList.groupBy {
                viewMode.getGroupingKey(it.dateAdded, zoneId)
            }.mapValues { (_, items) ->
                items.toImmutableList()
            }.toImmutableMap()
    }
}