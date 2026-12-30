package com.myurrrjj.chronicle.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.core.work.runner.SearchSyncRunner
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltWorker
class FastMetadataLaneWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val searchSyncRunner: SearchSyncRunner
) : CoroutineWorker(appContext, params) {


    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val forceScan = inputData.getBoolean(KEY_FORCE_SCAN, false)
        when (searchSyncRunner.run(forceScan = forceScan, runAttemptCount = runAttemptCount)) {
            RunnerOutcome.SUCCESS -> Result.success()
            RunnerOutcome.RETRY -> Result.retry()
            RunnerOutcome.FAILURE -> Result.failure()
        }
    }

    companion object {
        const val KEY_FORCE_SCAN = "force_scan"
    }
}