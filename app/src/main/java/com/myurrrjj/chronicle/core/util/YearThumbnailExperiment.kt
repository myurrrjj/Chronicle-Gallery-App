
package com.myurrrjj.chronicle.core.util

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.Size
import androidx.annotation.RequiresApi
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import java.io.File
import androidx.core.net.toUri
import java.util.concurrent.ConcurrentLinkedQueue

object YearThumbnailExperiment {
    private const val SUBSET_SIZE = 2048

    private var useSubset = false
    private var readFromRam = false

    @Volatile
    private var preloadedBitmaps: Map<File, Bitmap>? = null
    private const val RAW_DIRECTORY =
        "year_thumbnail_raw_experiment_v1"

    private var readRaw = false
    var initialViewMode: GalleryViewMode? = null
        private set
    private const val FAILED_FILE = "failed.txt"

    private var failedFiles: Set<String> = emptySet()
    private const val DIRECTORY = "year_thumbnail_experiment_v1"
    private const val THUMBNAIL_SIZE = 128
    private const val JPEG_QUALITY = 85
    private const val WORKERS = 4

    private var readDirectory: File? = null

    private fun directory(
        context: Context,
        raw: Boolean = false
    ): File = File(
        context.noBackupFilesDir,
        if (raw) RAW_DIRECTORY else DIRECTORY
    )

    private fun fileName(
        media: MediaAsset,
        raw: Boolean = false
    ): String {
        val type = if (media.isVideo) "video" else "image"
        val extension = if (raw) "rgb565" else "jpg"

        return "${type}_${media.id}.$extension"
    }

    fun limitMedia(media: List<MediaAsset>): List<MediaAsset> =
        if (useSubset) media.take(SUBSET_SIZE) else media

    suspend fun preloadIfNeeded(media: List<MediaAsset>) {
        if (!readFromRam || preloadedBitmaps != null) return

        preloadedBitmaps = withContext(Dispatchers.IO) {
            buildMap {
                for (item in media) {
                    ensureActive()

                    val file = fileFor(item) ?: continue

                    put(file, RawYearThumbnailCodec.read(file))
                }
            }
        }
    }

    fun preloadedBitmap(file: File): Bitmap? {
        if (!readFromRam) return null

        return checkNotNull(preloadedBitmaps?.get(file)) {
            "Missing preloaded bitmap: ${file.name}"
        }
    }

    fun configure(
        context: Context,
        enabled: Boolean,
        viewMode: GalleryViewMode? = null,
        raw: Boolean = false,
        subset: Boolean = false,
        ram: Boolean = false
    ){
        useSubset = subset
        readFromRam = ram
        preloadedBitmaps = null
        readRaw = raw

        readDirectory = if (enabled) {
            directory(context, raw)
        } else {
            null
        }

        failedFiles = readDirectory
            ?.resolve(FAILED_FILE)
            ?.readLines()
            ?.toSet()
            ?: emptySet()

        initialViewMode = viewMode
    }

    fun fileFor(media: MediaAsset): File? {
        val directory = readDirectory ?: return null
        val name = fileName(media, readRaw)

        return if (name in failedFiles) {
            null
        } else {
            directory.resolve(name)
        }
    }

    fun sourceFor(media: MediaAsset): Any? {
        val file = fileFor(media) ?: return null

        return if (readRaw) {
            RawYearThumbnail(file)
        } else {
            file
        }
    }
    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun prepare(
        context: Context,
        media: List<MediaAsset>,
        raw: Boolean = false
    ): Long = withContext(Dispatchers.IO) {

        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Experiment requires Android 10 or newer"
        }

        check(media.isNotEmpty()) {
            "Media library is empty"
        }

        val directory = directory(context, raw)
        if (directory.exists()) {
            check(directory.deleteRecursively())
        }

        check(directory.mkdirs() || directory.isDirectory)

        val resolver = context.contentResolver
        val size = Size(THUMBNAIL_SIZE, THUMBNAIL_SIZE)

        val failures = ConcurrentLinkedQueue<String>()

        val totalBytes = coroutineScope {
            List(WORKERS) { worker ->
                async {
                    var bytesWritten = 0L

                    for (index in worker until media.size step WORKERS) {
                        ensureActive()

                        val item = media[index]
                        val name = fileName(item, raw)
                        val file = directory.resolve(name)

                        val bitmap = try {
                            resolver.loadThumbnail(
                                item.uriString.toUri(),
                                size,
                                null
                            )
                        } catch (e: IOException) {
                            failures.add(name)

                            Log.w(
                                "YearThumbExperiment",
                                "Skipped ${item.id}: ${item.name} | " +
                                        "${item.mimeType} | ${e.message}"
                            )

                            continue
                        }

                        try {
                            if (raw) {
                                RawYearThumbnailCodec.write(bitmap, file)
                            } else {
                                file.outputStream().buffered().use { output ->
                                    check(
                                        bitmap.compress(
                                            Bitmap.CompressFormat.JPEG,
                                            JPEG_QUALITY,
                                            output
                                        )
                                    )
                                }
                            }

                            bytesWritten += file.length()
                        } finally {
                            bitmap.recycle()
                        }
                    }

                    bytesWritten
                }
            }.awaitAll().sum()
        }

        directory.resolve(FAILED_FILE)
            .writeText(failures.joinToString("\n"))

        Log.i(
            "YearThumbExperiment",
            "Successfully cached: ${media.size - failures.size}/${media.size}, " +
                    "Failed: ${failures.size}, Bytes: $totalBytes"
        )

        check(failures.size.toDouble() / media.size <= 0.01) {
            "More than 1% of thumbnails failed: ${failures.size}/${media.size}"
        }

        totalBytes
    }

}
