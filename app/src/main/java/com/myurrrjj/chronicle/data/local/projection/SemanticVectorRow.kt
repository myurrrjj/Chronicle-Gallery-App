package com.myurrrjj.chronicle.data.local.projection

class SemanticVectorRow(
    val mediaId: Long,
    val timestampMs: Long,
    val embeddingFp16: ByteArray
)
