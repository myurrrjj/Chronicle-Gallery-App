package com.myurrrjj.chronicle.core.util

import android.net.Uri
import android.os.Trace
import android.provider.MediaStore
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.Fetcher
import coil.request.Options
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.IOException

internal class RawThumbnailFetcher(
    private val file: File,
    private val size: Int,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): DrawableResult? {
        Trace.beginSection("thumb:raw")

        return try {
            val bitmap = RawThumbnailCodec.read(
                file = file,
                size = size
            )

            if (!ThumbnailConfig.mediaAccessGranted) {
                bitmap.recycle()
                throw SecurityException("Media access revoked")
            }

            DrawableResult(
                drawable = bitmap.toDrawable(
                    options.context.resources
                ),
                isSampled = true,
                dataSource = DataSource.DISK
            )

        } catch (e: CancellationException) {
            throw e

        } catch (_: IOException) {
            null

        } catch (_: IllegalStateException) {
            null

        } finally {
            Trace.endSection()
        }
    }

    class Factory(
        private val store: RawThumbnailStore
    ) : Fetcher.Factory<Uri> {

        override fun create(
            data: Uri,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher? {

            if (!ThumbnailConfig.mediaAccessGranted) {
                return null
            }

            if (
                data.scheme != "content" ||
                data.authority != MediaStore.AUTHORITY
            ) {
                return null
            }

            if (
                options.parameters
                    .value<Boolean>("is_thumbnail") != true
            ) {
                return null
            }

            val size = options.parameters
                .value<Int>("raw_thumbnail_size")
                ?: return null

            if (!ThumbnailConfig.enabledFor(size)) {
                return null
            }

            val cacheKey = options.parameters
                .value<String>("raw_thumbnail_key")
                ?: return null


            if (!store.isCached(cacheKey, size)) {
                return null
            }

            return RawThumbnailFetcher(
                file = store.fileFor(cacheKey, size),
                size = size,
                options = options
            )
        }
    }
}