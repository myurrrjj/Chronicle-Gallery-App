package com.myurrrjj.chronicle.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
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
                runAttemptCount = runAttemptCount, onPromoteForeground = { _, _, _ ->
                })
            if (locationOutcome == RunnerOutcome.RETRY) {
                shouldRetry = true
            }
        }

        if (shouldRetry) Result.retry() else Result.success()
    }


    companion object {
        const val KEY_RUN_THUMBNAILS = "run_thumbnails"
        const val KEY_RUN_LOCATIONS = "run_locations"
    }
}