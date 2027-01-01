package com.myurrrjj.chronicle.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.myurrrjj.chronicle.R
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest


@HiltWorker
class ModelDownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val registry: BackgroundTaskRegistry,
    private val orchestrator: GalleryWorkOrchestrator
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = createForegroundInfo(0L, 0L)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelFile = SemanticModelConfig.modelFile(appContext)
        val tempFile = SemanticModelConfig.tempDownloadFile(appContext)

        if (SemanticModelConfig.isModelDownloaded(appContext)) {
            registry.completeModelDownload(modelFile.length())
            orchestrator.onSemanticModelDownloaded()
            return@withContext Result.success()
        }

        if (modelFile.exists() && modelFile.length() == SemanticModelConfig.MODEL_SIZE_BYTES) {
            if (sha256(modelFile) == SemanticModelConfig.MODEL_SHA256) {
                SemanticModelConfig.writeVerifiedMarker(appContext)
                registry.completeModelDownload(modelFile.length())
                orchestrator.onSemanticModelDownloaded()
                return@withContext Result.success()
            }
            modelFile.delete()
        }


        val directory = SemanticModelConfig.modelDirectory(appContext)
        if (!directory.exists() && !directory.mkdirs()) {
            registry.failModelDownload("Couldn't create the model folder.")
            return@withContext Result.failure()
        }

        val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
        val requiredFree =
            (SemanticModelConfig.MIN_FREE_STORAGE_BYTES - existingBytes).coerceAtLeast(0L)
        if (StatFs(directory.path).availableBytes < requiredFree) {
            registry.failModelDownload("Not enough free storage. Free up space and try again.")
            return@withContext Result.failure()
        }

        var connection: HttpURLConnection? = null

        try {
            promoteToForeground(0L, 0L)

            var resumedBytes = existingBytes
            var activeConnection =
                openConnection(SemanticModelConfig.MODEL_DOWNLOAD_URL, resumedBytes)
            connection = activeConnection
            var responseCode = activeConnection.responseCode

            if (responseCode == HTTP_RANGE_NOT_SATISFIABLE) {
                tempFile.delete()
                registry.resetModelDownload()
                return@withContext Result.retry()
            }

            if (responseCode == HttpURLConnection.HTTP_PARTIAL && parseContentRangeStart(
                    activeConnection
                ) != resumedBytes
            ) {
                activeConnection.disconnect()
                tempFile.delete()
                resumedBytes = 0L
                activeConnection = openConnection(SemanticModelConfig.MODEL_DOWNLOAD_URL, 0L)
                connection = activeConnection
                responseCode = activeConnection.responseCode
            }

            val append = responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!append && responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("Unexpected server response $responseCode")
            }


            val totalBytes = if (append) {
                parseContentRangeTotal(activeConnection)
                    ?: (resumedBytes + activeConnection.contentLengthLong).coerceAtLeast(0L)
            } else {
                activeConnection.contentLengthLong.coerceAtLeast(0L)
            }

            var downloaded = if (append) resumedBytes else 0L

            var lastReportedBytes = downloaded
            var lastReportTime = SystemClock.elapsedRealtime()

            registry.reportModelDownload(downloaded, totalBytes)

            activeConnection.inputStream.use { input ->
                FileOutputStream(tempFile, append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = SystemClock.elapsedRealtime()
                        val step = if (totalBytes > 0L) {
                            (totalBytes / 100L).coerceAtLeast(1L)
                        } else {
                            REPORT_MIN_STEP_BYTES
                        }
                        val dueByTime = now - lastReportTime >= REPORT_INTERVAL_MS
                        val dueByBytes = downloaded - lastReportedBytes >= step
                        if (dueByTime || dueByBytes) {
                            lastReportTime = now
                            lastReportedBytes = downloaded
                            registry.reportModelDownload(downloaded, totalBytes)
                            promoteToForeground(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (totalBytes > 0L && downloaded != totalBytes) {
                throw IOException("Incomplete download")
            }

            if (tempFile.length() != SemanticModelConfig.MODEL_SIZE_BYTES || sha256(tempFile) != SemanticModelConfig.MODEL_SHA256) {
                tempFile.delete()
                throw IOException("Model verification failed")
            }

            moveIntoPlace(tempFile, modelFile)
            SemanticModelConfig.writeVerifiedMarker(appContext)
            registry.completeModelDownload(modelFile.length())
            orchestrator.onSemanticModelDownloaded()
            Result.success()

        } catch (e: CancellationException) {
            registry.resetModelDownload()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Model download failed on attempt $runAttemptCount", e)
            if (runAttemptCount < MAX_ATTEMPTS - 1) {
                registry.resetModelDownload()
                Result.retry()
            } else {
                registry.failModelDownload(
                    "Couldn't download the model. Check your connection and try again."
                )
                Result.failure()
            }
        } finally {
            connection?.disconnect()
        }
    }

    private suspend fun promoteToForeground(downloaded: Long, total: Long) {
        try {
            setForeground(createForegroundInfo(downloaded, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not enter foreground mode", e)
        }
    }

    private fun openConnection(url: String, startByte: Long): HttpURLConnection {
        var target = URL(url)
        repeat(MAX_REDIRECTS) {
            val connection = target.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (startByte > 0L) {
                connection.setRequestProperty("Range", "bytes=$startByte-")
            }
            connection.connect()

            if (connection.responseCode in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (location.isNullOrBlank()) throw IOException("Redirect without a target")
                target = URL(target, location)
            } else {
                return connection
            }
        }
        throw IOException("Too many redirects")
    }

    private fun parseContentRangeTotal(connection: HttpURLConnection): Long? {
        val header = connection.getHeaderField("Content-Range") ?: return null
        return header.substringAfterLast('/').trim().toLongOrNull()
    }

    private fun parseContentRangeStart(connection: HttpURLConnection): Long? {
        val header = connection.getHeaderField("Content-Range") ?: return null
        return header.substringAfter("bytes ").substringBefore("-").trim().toLongOrNull()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }


    private fun moveIntoPlace(tempFile: File, modelFile: File) {
        val source = tempFile.toPath()
        val target = modelFile.toPath()
        try {
            Files.move(
                source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
        } catch (e: IOException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun createForegroundInfo(downloaded: Long, total: Long): ForegroundInfo {
        val manager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, "On-Device AI Model", NotificationManager.IMPORTANCE_LOW
            )
        )
        val percent = if (total > 0L) {
            ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val text = if (total > 0L) {
            "Downloading Smart Search model · $percent%"
        } else {
            "Downloading Smart Search model"
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setContentTitle("Chronicle: Smart Search").setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_monochrome).setOngoing(true).setOnlyAlertOnce(true)

        if (total > 0L) builder.setProgress(100, percent, false)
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

    private companion object {
        const val TAG = "ModelDownloadWorker"
        const val CHANNEL_ID = "model_download_channel"
        const val NOTIFICATION_ID = 1002
        const val CONNECT_TIMEOUT_MS = 30_000
        const val READ_TIMEOUT_MS = 30_000
        const val BUFFER_SIZE = 64 * 1024
        const val REPORT_INTERVAL_MS = 300L
        const val REPORT_MIN_STEP_BYTES = 1024L * 1024L
        const val MAX_REDIRECTS = 5
        const val MAX_ATTEMPTS = 3
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
