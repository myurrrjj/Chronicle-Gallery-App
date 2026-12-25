package com.myurrrjj.chronicle.data.local.projection

data class MediaPersonLabelRow(
    val mediaId: Long, val personLabel: String
)

data class NamedClusterStamp(
    val clusterId: Long, val personLabel: String, val lastUpdatedAt: Long
)