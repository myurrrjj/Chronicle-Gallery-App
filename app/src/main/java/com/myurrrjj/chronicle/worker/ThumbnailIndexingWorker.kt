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
import com.myurrrjj.chronicle.core.util.RawThumbnailStore
import com.myurrrjj.chronicle.core.util.RawThumbnailCodec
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
            !ThumbnailConfig.USE_RAW_THUMBNAILS ||
            ThumbnailConfig.isBenchmarkComparison ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            !hasFullMediaAccess(applicationContext)
        ) {
            return Result.success()
        }

        try {
            val media = mediaRepository.getAllMedia().first()

            val targets = media.asSequence()
                .filter { it.thumbnailCacheKey != null }
                .take(MAX_THUMBNAILS)
                .toList()

            if (media.isNotEmpty() && targets.isEmpty()) {
                return Result.success()
            }

            if (!hasFullMediaAccess(applicationContext)) {
                return Result.success()
            }

            val keepKeys = targets
                .mapNotNull { it.thumbnailCacheKey }
                .toSet()

            thumbnailStore.deleteExperimentalCaches()
            thumbnailStore.prune(keepKeys)

            val resolver = applicationContext.contentResolver

            val size = Size(
                RawThumbnailCodec.SIZE,
                RawThumbnailCodec.SIZE
            )

            val start = SystemClock.elapsedRealtime()

            var generated = 0
            var reused = 0
            var failed = 0

            for (item in targets) {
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

                if (thumbnailStore.isCached(key)) {
                    reused++
                    continue
                }

                val bitmap = try {
                    resolver.loadThumbnail(
                        item.uriString.toUri(),
                        size,
                        null
                    )
                } catch (_: IOException) {
                    failed++
                    continue
                } catch (_: IllegalArgumentException) {
                    failed++
                    continue
                }

                try {
                    currentCoroutineContext().ensureActive()

                    if (!hasFullMediaAccess(applicationContext)) {
                        return Result.success()
                    }

                    thumbnailStore.write(key, bitmap)
                    generated++

                } finally {
                    bitmap.recycle()
                }
            }

            Log.i(
                TAG,
                "Completed: generated=$generated, " +
                        "reused=$reused, failed=$failed, " +
                        "total=${targets.size}, " +
                        "elapsed=${SystemClock.elapsedRealtime() - start}ms"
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

        private const val TAG = "ThumbnailIndexing"
        private const val MAX_THUMBNAILS = 16_384
        private const val MAX_RUNTIME_MS = 7 * 60 * 1000L

        private val syncMutex = Mutex()
    }
}