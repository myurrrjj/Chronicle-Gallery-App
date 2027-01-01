package com.myurrrjj.chronicle.core.ml

import android.content.ContentValues.TAG
import android.content.Context
import android.os.BatteryManager
import android.os.Process
import android.util.Log
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MlCpuController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val maxCores = Runtime.getRuntime().availableProcessors()

    init {
        Log.i(
            TAG,
            ">>> ML CPU CONTROLLER INIT: maxCores=$maxCores " +
                    "(Runtime.getRuntime().availableProcessors()) <<<"
        )
    }

    private val backgroundExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "chronicle-ml-background").apply { isDaemon = true }


    }

    val mlBackgroundDispatcher: CoroutineDispatcher = backgroundExecutor.asCoroutineDispatcher()
    suspend fun currentProfile(): MlCpuProfile {
        val boostEnabled = settingsRepository.settings.first().boostCpuWhileCharging
        return if (boostEnabled && isCharging()) {
            MlCpuProfile.chargingBoost(maxCores)

        } else {
            MlCpuProfile.QUIET
        }
    }

    suspend fun paceAfterItem(profile: MlCpuProfile) {
        if (profile.interItemDelayMs > 0L) {
            delay(profile.interItemDelayMs)
        }
    }

    suspend fun paceAfterVideoFrame(profile: MlCpuProfile) {
        if (profile.videoFrameDelayMs > 0L) {
            delay(profile.videoFrameDelayMs)
        }
    }

    private fun isCharging(): Boolean {
        val batteryManager = context.getSystemService(BatteryManager::class.java) ?: return false
        return batteryManager.isCharging
    }
}