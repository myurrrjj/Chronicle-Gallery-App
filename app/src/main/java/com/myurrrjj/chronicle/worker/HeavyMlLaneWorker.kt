package com.myurrrjj.chronicle.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.myurrrjj.chronicle.R
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.core.work.runner.FaceIndexingRunner
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.core.work.runner.SemanticIndexingRunner
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltWorker
class HeavyMlLaneWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val gate: MlExecutionGate,
    private val faceIndexingRunner: FaceIndexingRunner,
    private val semanticIndexingRunner: SemanticIndexingRunner,
    private val settingsRepository: SettingsRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo("Starting on-device indexing…", 0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val runFaces = inputData.getBoolean(KEY_RUN_FACES, false)
        val runSemantic = inputData.getBoolean(KEY_RUN_SEMANTIC, false)
        val triggerSource = inputData.getString(KEY_TRIGGER_SOURCE) ?: "Manual"

        if (!runFaces && !runSemantic) {
            return@withContext Result.success()
        }
        if (gate.isHeavyMlActive.value) {
            return@withContext Result.success()
        }

        gate.withHeavyMlLock {
            val outcomes = mutableListOf<RunnerOutcome>()

            if (runFaces) {
                outcomes.add(
                    faceIndexingRunner.run(
                        runAttemptCount = runAttemptCount,
                        onProgressNotification = { _, _, _ -> }
                    )
                )
            }

            if (runSemantic) {
                val outcome = semanticIndexingRunner.run(
                    runAttemptCount = runAttemptCount,
                    onProgressNotification = { _, _, _ -> }
                )
                outcomes.add(outcome)
                if (triggerSource != "Manual") {
                    val stamp = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())
                    settingsRepository.appendSemanticAutoRunLog("$stamp | $triggerSource | ${outcome.name}")
                }
            }

            when {
                outcomes.any { it == RunnerOutcome.FAILURE } -> Result.failure()
                outcomes.any { it == RunnerOutcome.RETRY } -> Result.retry()
                else -> Result.success()
            }
        }
    }

    private fun createForegroundInfo(text: String, processed: Int, total: Int): ForegroundInfo {
        val manager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "On-Device AI Indexing",
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setContentTitle("Chronicle: On-Device AI").setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_monochrome).setOngoing(true).setOnlyAlertOnce(true)

        if (total > 0) builder.setProgress(total, processed, false)
        else builder.setProgress(0, 0, true)

        val notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_RUN_FACES = "run_faces"
        const val KEY_RUN_SEMANTIC = "run_semantic"
        const val KEY_TRIGGER_SOURCE = "trigger_source"
        private const val CHANNEL_ID = "heavy_ml_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
