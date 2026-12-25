package com.myurrrjj.chronicle.core.work.runner

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.core.net.toUri
import com.myurrrjj.chronicle.core.util.RawThumbnailStore
import com.myurrrjj.chronicle.core.util.ThumbnailConfig
import com.myurrrjj.chronicle.core.util.hasFullMediaAccess
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThumbnailWarmupRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val thumbnailStore: RawThumbnailStore,
    private val gate: MlExecutionGate,
    private val registry: BackgroundTaskRegistry
) {
    private val syncMutex = Mutex()

    suspend fun run(runAttemptCount: Int): RunnerOutcome = syncMutex.withLock {
        if (!ThumbnailConfig.enabled || ThumbnailConfig.isBenchmarkComparison || Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !hasFullMediaAccess(
                context
            )
        ) {
            return@withLock RunnerOutcome.SUCCESS
        }

        try {
            val sizes = ThumbnailConfig.enabledSizes
            if (sizes.isEmpty()) {
                return@withLock RunnerOutcome.SUCCESS
            }

            val media = mediaRepository.getAllMedia().first()
            val maxItems = sizes.maxOf { ThumbnailConfig.maxItems(it) }
            val targets =
                media.asSequence().filter { it.thumbnailCacheKey != null }.take(maxItems).toList()

            if (targets.isEmpty()) {
                return@withLock RunnerOutcome.SUCCESS
            }

            thumbnailStore.deleteExperimentalCaches()
            thumbnailStore.deleteObsoleteSizes()

            for (size in sizes) {
                val keepKeys =
                    targets.take(ThumbnailConfig.maxItems(size)).mapNotNull { it.thumbnailCacheKey }
                        .toSet()
                thumbnailStore.prune(size = size, keepKeys = keepKeys)
            }

            val resolver = context.contentResolver
            val start = SystemClock.elapsedRealtime()
            var processed = 0
            registry.reportThumbnails(isRunning = true, processed = 0, total = targets.size)

            for ((index, item) in targets.withIndex()) {
                currentCoroutineContext().ensureActive()
                gate.waitIfBusyForBackgroundWork()

                if (SystemClock.elapsedRealtime() - start > MAX_RUNTIME_MS) {
                    registry.reportThumbnails(
                        isRunning = false,
                        processed = processed,
                        total = targets.size
                    )
                    return@withLock RunnerOutcome.RETRY
                }

                if (!hasFullMediaAccess(context)) {
                    registry.reportThumbnails(
                        isRunning = false,
                        processed = processed,
                        total = targets.size
                    )
                    return@withLock RunnerOutcome.SUCCESS
                }

                val key = item.thumbnailCacheKey ?: continue
                val missingSizes = sizes.filter { size ->
                    index < ThumbnailConfig.maxItems(size) && !thumbnailStore.isCached(key, size)
                }

                if (missingSizes.isNotEmpty()) {
                    val sourceSize = missingSizes.maxOrNull()!!
                    val bitmap = try {
                        resolver.loadThumbnail(
                            item.uriString.toUri(),
                            Size(sourceSize, sourceSize),
                            null
                        )
                    } catch (_: IOException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }

                    if (bitmap != null) {
                        try {
                            for (size in missingSizes) {
                                currentCoroutineContext().ensureActive()
                                if (!hasFullMediaAccess(context)) {
                                    registry.reportThumbnails(
                                        isRunning = false,
                                        processed = processed,
                                        total = targets.size
                                    )
                                    return@withLock RunnerOutcome.SUCCESS
                                }
                                thumbnailStore.write(cacheKey = key, bitmap = bitmap, size = size)
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }

                processed++
                if (processed % BATCH_YIELD_INTERVAL == 0) {
                    registry.reportThumbnails(
                        isRunning = true,
                        processed = processed,
                        total = targets.size
                    )
                    delay(BATCH_YIELD_MS)
                }
            }

            registry.reportThumbnails(
                isRunning = false,
                processed = targets.size,
                total = targets.size
            )
            RunnerOutcome.SUCCESS

        } catch (e: CancellationException) {
            registry.reportThumbnails(isRunning = false, processed = 0, total = 0)
            throw e
        } catch (_: SecurityException) {
            registry.reportThumbnails(isRunning = false, processed = 0, total = 0)
            RunnerOutcome.SUCCESS
        } catch (e: Exception) {
            Log.e(TAG, "Thumbnail warm-up failed", e)
            registry.reportThumbnails(isRunning = false, processed = 0, total = 0)
            if (runAttemptCount < 3) RunnerOutcome.RETRY else RunnerOutcome.FAILURE
        }
    }

    companion object {
        private const val TAG = "ThumbnailWarmupRunner"
        private const val MAX_RUNTIME_MS = 7 * 60 * 1000L
        private const val BATCH_YIELD_INTERVAL = 30
        private const val BATCH_YIELD_MS = 25L
    }
}