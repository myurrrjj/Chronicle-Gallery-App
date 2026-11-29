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

    private val directory = root
        .resolve("raw_thumbnails_v1")
        .resolve("128")

    internal fun fileFor(cacheKey: String): File =
        directory.resolve("$cacheKey.rgb565")

    fun isCached(cacheKey: String): Boolean {
        val file = fileFor(cacheKey)

        return file.isFile &&
                file.length() == RawThumbnailCodec.BYTE_COUNT.toLong()
    }

    fun write(cacheKey: String, bitmap: Bitmap) {
        val target = fileFor(cacheKey)

        check(directory.mkdirs() || directory.isDirectory)

        val temporary = File.createTempFile(
            "thumbnail-",
            ".tmp",
            directory
        )

        try {
            RawThumbnailCodec.write(bitmap, temporary)

            check(
                temporary.length() ==
                        RawThumbnailCodec.BYTE_COUNT.toLong()
            )

            check(temporary.renameTo(target))
        } finally {
            temporary.delete()
        }
    }

    fun prune(keepKeys: Set<String>) {
        directory.listFiles()?.forEach { file ->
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

    fun deleteExperimentalCaches() {
        root.resolve("year_thumbnail_experiment_v1")
            .deleteRecursively()

        root.resolve("year_thumbnail_raw_experiment_v1")
            .deleteRecursively()
    }
}