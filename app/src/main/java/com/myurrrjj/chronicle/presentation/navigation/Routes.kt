package com.myurrrjj.chronicle.presentation.navigation

import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable
    data object Gallery : Route

    @Serializable
    data object DirtyTest : Route

    @Serializable
    data class Detail(val mediaId: Long, val initialSeekMs: Long? = null) : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data object Search : Route

    @Serializable
    data object PhotoMap : Route

    @Serializable
    data object FaceLab : Route

    @Serializable
    data object EmbeddingBench : Route

    @Serializable
    data object SemanticCalibration : Route

}
