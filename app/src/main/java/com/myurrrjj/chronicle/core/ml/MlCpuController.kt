package com.myurrrjj.chronicle.core.ml

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class MlCpuController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val maxCores = Runtime.getRuntime().availableProcessors()
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private val backgroundExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "chronicle-ml-background").apply { isDaemon = true }
    }

    private val _superBoost = MutableStateFlow<Set<IndexingPipeline>>(emptySet())
    val superBoost: StateFlow<Set<IndexingPipeline>> = _superBoost.asStateFlow()

    val mlBackgroundDispatcher: CoroutineDispatcher = backgroundExecutor.asCoroutineDispatcher()
    fun setSuperBoost(pipelines: Set<IndexingPipeline>) {
        _superBoost.value = pipelines
    }

    fun clearSuperBoost() {
        _superBoost.value = emptySet()
    }


    suspend fun <T> runOnMlThread(block: () -> T): T =
        withContext(mlBackgroundDispatcher) { block() }

    suspend fun currentProfile(): MlCpuProfile {
        if (_superBoost.value.isNotEmpty()) return MlCpuProfile.superBoost(maxCores)
        val boostEnabled = settingsRepository.settings.first().indexing.boostWhileCharging

        return when {
            !isScreenOn() -> MlCpuProfile.idle(maxCores)
            boostEnabled && isCharging() -> MlCpuProfile.idle(maxCores)
            else -> MlCpuProfile.ACTIVE
        }
    }

    suspend fun paceAfterItem(profile: MlCpuProfile) {
        if (profile.interItemDelayMs > 0L) {
            delay(profile.interItemDelayMs.milliseconds)
        }
    }

    suspend fun paceAfterVideoFrame(profile: MlCpuProfile) {
        if (profile.videoFrameDelayMs > 0L) {
            delay(profile.videoFrameDelayMs.milliseconds)
        }
    }

    private fun isCharging(): Boolean {
        val batteryManager = context.getSystemService(BatteryManager::class.java) ?: return false
        return batteryManager.isCharging
    }

    fun isScreenOn(): Boolean = powerManager?.isInteractive ?: true

}