package com.myurrrjj.chronicle.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.myurrrjj.chronicle.R
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.core.work.runner.FaceIndexingRunner
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.core.work.runner.SemanticIndexingRunner
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingTrigger
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltWorker
class HeavyMlLaneWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val gate: MlExecutionGate,
    private val mlCpuController: MlCpuController,
    private val faceIndexingRunner: FaceIndexingRunner,
    private val semanticIndexingRunner: SemanticIndexingRunner
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val pipelines = readPipelines()
        val trigger = readTrigger()

        if (pipelines.isEmpty()) return@withContext Result.success()

        if (trigger == IndexingTrigger.SUPER_BOOST) {
            if (mlCpuController.superBoost.value.isEmpty()) return@withContext Result.success()
            promoteToForeground(0, 0)
        } else if (gate.isHeavyMlActive.value) {
            return@withContext Result.success()
        }

        var lastNotifyMs = 0L
        val onProgress: suspend (String, Int, Int) -> Unit = { _, processed, total ->
            if (trigger == IndexingTrigger.SUPER_BOOST) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastNotifyMs >= NOTIFY_INTERVAL_MS) {
                    lastNotifyMs = now
                    promoteToForeground(processed, total)
                }
            }
        }

        try {
            gate.withHeavyMlLock {
                var outcome = RunnerOutcome.SUCCESS
                val profile = mlCpuController.currentProfile()
                val sliceBudgetMs = if (profile.maxSliceDurationMs > 0L) {
                    profile.maxSliceDurationMs / pipelines.size
                } else {
                    0L
                }
                if (IndexingPipeline.PEOPLE in pipelines) {
                    val faceOutcome = faceIndexingRunner.run(
                        runAttemptCount = runAttemptCount,
                        trigger = trigger,
                        sliceBudgetMs = sliceBudgetMs,
                        onProgressNotification = onProgress
                    )
                    outcome = worse(outcome, faceOutcome)
                }

                if (IndexingPipeline.SMART_SEARCH in pipelines) {
                    val semanticOutcome = semanticIndexingRunner.run(
                        runAttemptCount = runAttemptCount,
                        trigger = trigger,
                        sliceBudgetMs = sliceBudgetMs,
                        onProgressNotification = onProgress
                    )
                    outcome = worse(outcome, semanticOutcome)
                }

                when (outcome) {
                    RunnerOutcome.FAILURE -> if (trigger == IndexingTrigger.SUPER_BOOST) Result.failure() else Result.success()

                    RunnerOutcome.RETRY -> Result.retry()
                    RunnerOutcome.SUCCESS -> Result.success()
                }
            }
        } finally {
            if (trigger == IndexingTrigger.SUPER_BOOST) {
                mlCpuController.clearSuperBoost()
                gate.clearPreempt()
            }
        }
    }

    private suspend fun promoteToForeground(processed: Int, total: Int) {
        try {
            setForeground(createForegroundInfo(processed, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not enter foreground mode", e)
        }
    }

    private fun createForegroundInfo(processed: Int, total: Int): ForegroundInfo {
        val manager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Indexing", NotificationManager.IMPORTANCE_LOW)
        )

        val stopIntent = PendingIntent.getBroadcast(
            appContext,
            0,
            Intent(appContext, SuperBoostStopReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (total > 0) "Indexed $processed of $total items" else "Starting…"
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setContentTitle("Chronicle: Super Boost").setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_monochrome).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, "Stop", stopIntent)

        if (total > 0) builder.setProgress(total, processed, false)
        else builder.setProgress(0, 0, true)

        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun readPipelines(): Set<IndexingPipeline> {
        val raw = inputData.getString(KEY_PIPELINES) ?: return emptySet()
        return raw.split(",")
            .mapNotNull { name -> IndexingPipeline.entries.firstOrNull { it.name == name } }.toSet()
    }

    private fun readTrigger(): IndexingTrigger {
        val raw = inputData.getString(KEY_TRIGGER) ?: return IndexingTrigger.PERIODIC
        return IndexingTrigger.entries.firstOrNull { it.name == raw } ?: IndexingTrigger.PERIODIC
    }

    private fun worse(a: RunnerOutcome, b: RunnerOutcome): RunnerOutcome = when {
        a == RunnerOutcome.FAILURE || b == RunnerOutcome.FAILURE -> RunnerOutcome.FAILURE
        a == RunnerOutcome.RETRY || b == RunnerOutcome.RETRY -> RunnerOutcome.RETRY
        else -> RunnerOutcome.SUCCESS
    }

    companion object {
        const val KEY_PIPELINES = "pipelines"
        const val KEY_TRIGGER = "trigger"
        private const val TAG = "HeavyMlLaneWorker"
        private const val CHANNEL_ID = "chronicle_super_boost"
        private const val NOTIFICATION_ID = 2002
        private const val NOTIFY_INTERVAL_MS = 1_000L
    }
}
