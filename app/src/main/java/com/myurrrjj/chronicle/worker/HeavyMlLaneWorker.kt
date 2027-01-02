package com.myurrrjj.chronicle.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.core.work.runner.FaceIndexingRunner
import com.myurrrjj.chronicle.core.work.runner.RunnerOutcome
import com.myurrrjj.chronicle.core.work.runner.SemanticIndexingRunner
import com.myurrrjj.chronicle.domain.model.IndexingPipeline
import com.myurrrjj.chronicle.domain.model.IndexingTrigger
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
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

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val pipelines = readPipelines()
        val trigger = readTrigger()

        if (pipelines.isEmpty()) return@withContext Result.success()

        if (trigger == IndexingTrigger.SUPER_BOOST) {
            if (mlCpuController.superBoost.value.isEmpty()) return@withContext Result.success()
        } else if (gate.isHeavyMlActive.value) {
            return@withContext Result.success()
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
                        onProgressNotification = { _, _, _ -> }
                    )
                    outcome = worse(outcome, faceOutcome)
                }

                if (IndexingPipeline.SMART_SEARCH in pipelines) {
                    val semanticOutcome = semanticIndexingRunner.run(
                        runAttemptCount = runAttemptCount,
                        trigger = trigger,
                        sliceBudgetMs = sliceBudgetMs,
                        onProgressNotification = { _, _, _ -> }
                    )
                    outcome = worse(outcome, semanticOutcome)
                }

                when (outcome) {
                    RunnerOutcome.FAILURE ->
                        if (trigger == IndexingTrigger.SUPER_BOOST) Result.failure() else Result.success()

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

    private fun readPipelines(): Set<IndexingPipeline> {
        val raw = inputData.getString(KEY_PIPELINES) ?: return emptySet()
        return raw.split(",")
            .mapNotNull { name -> IndexingPipeline.entries.firstOrNull { it.name == name } }
            .toSet()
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
    }
}