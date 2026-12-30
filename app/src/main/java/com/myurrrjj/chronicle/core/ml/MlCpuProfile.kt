package com.myurrrjj.chronicle.core.ml

enum class MlCpuMode {
    QUIET_DEFAULT, CHARGING_BOOST
}


data class MlCpuProfile(
    val mode: MlCpuMode,
    val maxThreads: Int,
    val interItemDelayMs: Long,
    val videoFrameDelayMs: Long,
    val maxSliceDurationMs: Long,
    val batchSize: Int
) {
    companion object {
        val QUIET = MlCpuProfile(
            mode = MlCpuMode.QUIET_DEFAULT,
            maxThreads = 2,
            interItemDelayMs = 250L,
            videoFrameDelayMs = 150L,
            maxSliceDurationMs = 90_000L,
            batchSize = 5
        )

        fun chargingBoost(maxCores: Int): MlCpuProfile = MlCpuProfile(
            mode = MlCpuMode.CHARGING_BOOST,
            maxThreads = maxCores.coerceAtMost(4),
            interItemDelayMs = 40L,
            videoFrameDelayMs = 30L,
            maxSliceDurationMs = 180_000L,
            batchSize = 10
        )
    }
}