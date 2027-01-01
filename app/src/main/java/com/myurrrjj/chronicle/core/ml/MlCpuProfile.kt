package com.myurrrjj.chronicle.core.ml

enum class MlCpuMode {
    QUIET_DEFAULT, CHARGING_BOOST, SUPER_BOOST
}


data class MlCpuProfile(
    val mode: MlCpuMode,
    val maxThreads: Int,
    val interItemDelayMs: Long,
    val videoFrameDelayMs: Long,
    val maxSliceDurationMs: Long,
    val batchSize: Int,
    val useGpu: Boolean = false

) {
    companion object {
        val QUIET = MlCpuProfile(
            mode = MlCpuMode.QUIET_DEFAULT,
            maxThreads = 2,
            interItemDelayMs = 500L,
            videoFrameDelayMs = 250L,
            maxSliceDurationMs = 180_000L,
            batchSize = 5,
            useGpu = false
        )

        fun chargingBoost(maxCores: Int): MlCpuProfile = MlCpuProfile(
            mode = MlCpuMode.CHARGING_BOOST,
            maxThreads = maxCores.coerceAtMost(4),
            interItemDelayMs = 40L,
            videoFrameDelayMs = 30L,
            maxSliceDurationMs = 300_000L,
            batchSize = 10,
            useGpu = false
        )

        fun superBoost(maxCores: Int): MlCpuProfile = MlCpuProfile(
            mode = MlCpuMode.SUPER_BOOST,
            maxThreads = maxCores.coerceAtMost(6),
            interItemDelayMs = 0L,
            videoFrameDelayMs = 0L,
            maxSliceDurationMs = 0L,
            batchSize = 15,
            useGpu = true
        )
    }
}