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
import com.myurrrjj.chronicle.core.work.runner.LocationSyncRunner
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.core.work.runner.ThumbnailWarmupRunner
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltWorker
class BackgroundCacheLaneWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val thumbnailWarmupRunner: ThumbnailWarmupRunner,
    private val locationSyncRunner: LocationSyncRunner
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo =
        createForegroundInfo("Optimizing gallery cache…", 0, 0)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val runThumbnails = inputData.getBoolean(KEY_RUN_THUMBNAILS, true)
        val runLocations = inputData.getBoolean(KEY_RUN_LOCATIONS, true)

        var shouldRetry = false

        if (runThumbnails) {
            val thumbOutcome = thumbnailWarmupRunner.run(runAttemptCount = runAttemptCount)
            if (thumbOutcome == RunnerOutcome.RETRY) {
                shouldRetry = true
            }
        }

        if (runLocations) {
            val locationOutcome = locationSyncRunner.run(
                runAttemptCount = runAttemptCount, onPromoteForeground = { text, processed, total ->
                    setForeground(createForegroundInfo(text, processed, total))
                })
            if (locationOutcome == RunnerOutcome.RETRY) {
                shouldRetry = true
            }
        }

        if (shouldRetry) Result.retry() else Result.success()
    }

    private fun createForegroundInfo(text: String, processed: Int, total: Int): ForegroundInfo {
        val manager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, "Gallery Background Sync", NotificationManager.IMPORTANCE_LOW
            )
        )

        val builder =
            NotificationCompat.Builder(appContext, CHANNEL_ID).setContentTitle("Chronicle Gallery")
                .setContentText(text).setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setOngoing(true).setOnlyAlertOnce(true)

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

    companion object {
        const val KEY_RUN_THUMBNAILS = "run_thumbnails"
        const val KEY_RUN_LOCATIONS = "run_locations"
        private const val CHANNEL_ID = "background_cache_channel"
        private const val NOTIFICATION_ID = 1002
    }
}