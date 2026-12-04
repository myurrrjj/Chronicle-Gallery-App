package com.myurrrjj.chronicle.core.util

import android.content.Context
import android.graphics.Bitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RawThumbnailStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val root = context.noBackupFilesDir
    private val cacheDirectory = root.resolve("raw_thumbnails_v1")
    private fun directory(size: Int): File = cacheDirectory.resolve(size.toString())
    internal fun fileFor(
        cacheKey: String, size: Int
    ): File = directory(size).resolve("$cacheKey.rgb565")

    fun isCached(
        cacheKey: String, size: Int
    ): Boolean {
        val file = fileFor(cacheKey, size)

        return file.isFile && file.length() == RawThumbnailCodec.byteCount(size).toLong()
    }

    fun write(
        cacheKey: String, bitmap: Bitmap, size: Int
    ) {
        val directory = directory(size)
        val target = fileFor(cacheKey, size)

        check(directory.mkdirs() || directory.isDirectory)

        val temporary = File.createTempFile(
            "thumbnail-", ".tmp", directory
        )

        try {
            RawThumbnailCodec.write(
                source = bitmap, file = temporary, size = size
            )

            check(
                temporary.length() == RawThumbnailCodec.byteCount(size).toLong()
            )

            check(temporary.renameTo(target))

        } finally {
            temporary.delete()
        }
    }

    fun prune(
        size: Int, keepKeys: Set<String>
    ) {
        directory(size).listFiles()?.forEach { file ->

            val shouldDelete = when (file.extension) {
                "rgb565" -> file.nameWithoutExtension !in keepKeys
                "tmp" -> true
                else -> false
            }
            if (shouldDelete) {
                check(file.delete() || !file.exists())
            }
        }
    }

    fun deleteObsoleteSizes() {
        cacheDirectory.listFiles()?.forEach { directory ->
            val size = directory.name.toIntOrNull()
            if (directory.isDirectory && size != null && size != ThumbnailConfig.YEAR_SIZE && size != ThumbnailConfig.MONTH_SIZE) {
                check(directory.deleteRecursively())
            }
        }
    }

    fun deleteExperimentalCaches() {
        root.resolve("year_thumbnail_experiment_v1").deleteRecursively()

        root.resolve("year_thumbnail_raw_experiment_v1").deleteRecursively()
    }
}