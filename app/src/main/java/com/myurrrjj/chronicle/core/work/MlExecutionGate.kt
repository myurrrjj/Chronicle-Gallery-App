package com.myurrrjj.chronicle.core.work

import android.content.Context
import android.os.Build
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class MlExecutionGate @Inject constructor(
    @ApplicationContext context: Context
) {

    private val heavyMlMutex = Mutex()

    private val _isHeavyMlActive = MutableStateFlow(false)
    val isHeavyMlActive: StateFlow<Boolean> = _isHeavyMlActive.asStateFlow()

    private val _isGridScrolling = MutableStateFlow(false)
    val isGridScrolling: StateFlow<Boolean> = _isGridScrolling.asStateFlow()

    private val _isThermallyThrottled = MutableStateFlow(false)
    val isThermallyThrottled = _isThermallyThrottled.asStateFlow()

    private val _preemptRequested = MutableStateFlow(false)

    private val activeSearchCount = AtomicInteger(0)

    private val _isSearchActive = MutableStateFlow(false)
    val isSearchActive: StateFlow<Boolean> = _isSearchActive.asStateFlow()

    init {
        if (Build.VERSION.SDK_INT >= 29) {
            val powerManager = context.getSystemService(PowerManager::class.java)
            if (powerManager != null) {
                _isThermallyThrottled.value =
                    powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
                powerManager.addThermalStatusListener { stat ->
                    _isThermallyThrottled.value = stat >= PowerManager.THERMAL_STATUS_SEVERE
                }
            }
        }
    }

    fun setGridScrolling(scrolling: Boolean) {
        _isGridScrolling.value = scrolling
    }

    fun requestPreempt() {
        _preemptRequested.value = true
    }

    fun clearPreempt() {
        _preemptRequested.value = false
    }

    fun shouldPauseBackgroundWork(): Boolean =
        _isGridScrolling.value || _isSearchActive.value || _isThermallyThrottled.value || _preemptRequested.value


    suspend fun <T> withForegroundSearch(block: suspend () -> T): T {
        if (activeSearchCount.incrementAndGet() == 1) {
            _isSearchActive.value = true
        }
        try {
            return block()
        } finally {
            if (activeSearchCount.decrementAndGet() == 0) {
                _isSearchActive.value = false
            }
        }
    }

    suspend fun <T> withHeavyMlLock(block: suspend () -> T): T {
        return heavyMlMutex.withLock {
            _isHeavyMlActive.value = true
            try {
                block()
            } finally {
                _isHeavyMlActive.value = false
            }
        }
    }


    suspend fun waitIfBusyForBackgroundWork() {
        while (shouldPauseBackgroundWork() || _isHeavyMlActive.value) {
            currentCoroutineContext().ensureActive()
            val pauseMs = when {
                _isHeavyMlActive.value || _isThermallyThrottled.value -> 1_000L
                else -> 150L
            }
            delay(pauseMs.milliseconds)
        }
    }
}