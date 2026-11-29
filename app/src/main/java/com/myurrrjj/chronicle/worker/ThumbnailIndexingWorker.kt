package com.myurrrjj.chronicle.worker

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.core.net.toUri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.myurrrjj.chronicle.core.util.RawThumbnailCodec
import com.myurrrjj.chronicle.core.util.RawThumbnailStore
import com.myurrrjj.chronicle.core.util.ThumbnailConfig
import com.myurrrjj.chronicle.core.util.hasFullMediaAccess
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

@HiltWorker
class ThumbnailIndexingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val mediaRepository: MediaRepository,
    private val thumbnailStore: RawThumbnailStore
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                synchronize()
            }
        }

    private suspend fun synchronize(): Result {

        if (
            !ThumbnailConfig.enabled ||
            ThumbnailConfig.isBenchmarkComparison ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            !hasFullMediaAccess(applicationContext)
        ) {
            return Result.success()
        }

        try {
            val sizes = ThumbnailConfig.enabledSizes

            if (sizes.isEmpty()) {
                return Result.success()
            }

            val media = mediaRepository.getAllMedia().first()

            val maxItems = sizes.maxOf {
                ThumbnailConfig.maxItems(it)
            }

            val targets = media.asSequence()
                .filter { it.thumbnailCacheKey != null }
                .take(maxItems)
                .toList()

            if (media.isNotEmpty() && targets.isEmpty()) {
                return Result.success()
            }

            if (!hasFullMediaAccess(applicationContext)) {
                return Result.success()
            }

            thumbnailStore.deleteExperimentalCaches()

            for (size in sizes) {
                val keepKeys = targets
                    .take(ThumbnailConfig.maxItems(size))
                    .mapNotNull { it.thumbnailCacheKey }
                    .toSet()

                thumbnailStore.prune(
                    size = size,
                    keepKeys = keepKeys
                )
            }

            val resolver = applicationContext.contentResolver
            val start = SystemClock.elapsedRealtime()

            val startupCount = minOf(
                ThumbnailConfig.STARTUP_ITEMS,
                targets.size
            )

            val generated = sizes
                .associateWith { 0 }
                .toMutableMap()

            val reused = sizes
                .associateWith { 0 }
                .toMutableMap()

            var failed = 0

            for ((index, item) in targets.withIndex()) {

                currentCoroutineContext().ensureActive()

                if (
                    SystemClock.elapsedRealtime() - start >
                    MAX_RUNTIME_MS
                ) {
                    return Result.retry()
                }

                if (!hasFullMediaAccess(applicationContext)) {
                    return Result.success()
                }

                val key = item.thumbnailCacheKey ?: continue

                val missingSizes = sizes.filter { size ->

                    if (index >= ThumbnailConfig.maxItems(size)) {
                        false
                    } else if (
                        thumbnailStore.isCached(key, size)
                    ) {
                        reused[size] =
                            reused.getValue(size) + 1

                        false
                    } else {
                        true
                    }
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

                    if (bitmap == null) {
                        failed += missingSizes.size

                    } else {
                        try {
                            for (size in missingSizes) {

                                currentCoroutineContext()
                                    .ensureActive()

                                if (
                                    !hasFullMediaAccess(
                                        applicationContext
                                    )
                                ) {
                                    return Result.success()
                                }

                                thumbnailStore.write(
                                    cacheKey = key,
                                    bitmap = bitmap,
                                    size = size
                                )

                                generated[size] =
                                    generated.getValue(size) + 1
                            }

                        } finally {
                            bitmap.recycle()
                        }
                    }
                }

                if (index + 1 == startupCount) {
                    setProgress(
                        workDataOf(
                            KEY_STARTUP_READY to true
                        )
                    )
                }
            }

            Log.i(
                TAG,
                "Completed: generated=$generated, " +
                        "reused=$reused, " +
                        "failed=$failed, " +
                        "total=${targets.size}, " +
                        "elapsed=" +
                        "${SystemClock.elapsedRealtime() - start}ms"
            )

            return Result.success()

        } catch (e: CancellationException) {
            throw e

        } catch (_: SecurityException) {
            return Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Thumbnail indexing failed", e)

            return if (runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.failure()
            }
        }
    }

    companion object {

        const val WORK_NAME = "thumbnail_indexing"

        const val KEY_STARTUP_READY =
            "thumbnail_startup_ready"

        private const val TAG = "ThumbnailIndexing"

        private const val MAX_RUNTIME_MS =
            7 * 60 * 1000L

        private val syncMutex = Mutex()
    }
}