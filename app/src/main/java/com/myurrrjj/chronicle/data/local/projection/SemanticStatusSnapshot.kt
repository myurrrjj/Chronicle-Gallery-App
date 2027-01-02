package com.myurrrjj.chronicle.data.local.projection

data class SemanticStatusSnapshot(
    val mediaId: Long,
    val contentRevision: String,
    val statusState: Int,
    val attemptCount: Int
)
