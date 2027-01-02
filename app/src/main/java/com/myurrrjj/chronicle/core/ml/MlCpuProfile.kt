package com.myurrrjj.chronicle.core.ml

enum class MlCpuMode {
    ACTIVE, IDLE, SUPER_BOOST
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
        val ACTIVE = MlCpuProfile(
            mode = MlCpuMode.ACTIVE,
            maxThreads = 2,
            interItemDelayMs = 250L,
            videoFrameDelayMs = 100L,
            maxSliceDurationMs = 300_000L,
            batchSize = 5,
            useGpu = false
        )

        fun idle(maxCores: Int): MlCpuProfile = MlCpuProfile(
            mode = MlCpuMode.IDLE,
            maxThreads = maxCores.coerceAtMost(6),
            interItemDelayMs = 40L,
            videoFrameDelayMs = 30L,
            maxSliceDurationMs = 540_000L,
            batchSize = 15,
            useGpu = true
        )

        fun superBoost(maxCores: Int): MlCpuProfile = MlCpuProfile(
            mode = MlCpuMode.SUPER_BOOST,
            maxThreads = maxCores.coerceAtMost(8),
            interItemDelayMs = 0L,
            videoFrameDelayMs = 0L,
            maxSliceDurationMs = 0L,
            batchSize = 15,
            useGpu = true
        )
    }
}