
package com.myurrrjj.chronicle.core.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Trace
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.Fetcher
import coil.request.Options
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

internal data class RawYearThumbnail(
    val file: File
)

internal object RawYearThumbnailCodec {

    const val SIZE = 128
    const val BYTE_COUNT = SIZE * SIZE * 2

    private val buffers = ThreadLocal.withInitial {
        ByteBuffer.allocate(BYTE_COUNT)
    }

    fun write(source: Bitmap, file: File) {
        val readable = if (source.config == Bitmap.Config.HARDWARE) {
            checkNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
        } else {
            source
        }

        try {
            val thumbnail = Bitmap.createBitmap(
                SIZE,
                SIZE,
                Bitmap.Config.RGB_565
            )

            try {
                val edge = minOf(readable.width, readable.height)
                val left = (readable.width - edge) / 2
                val top = (readable.height - edge) / 2

                Canvas(thumbnail).drawBitmap(
                    readable,
                    Rect(left, top, left + edge, top + edge),
                    Rect(0, 0, SIZE, SIZE),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )

                check(thumbnail.byteCount == BYTE_COUNT)

                val buffer = buffers.get()!!
                buffer.clear()

                thumbnail.copyPixelsToBuffer(buffer)

                file.outputStream().use {
                    it.write(buffer.array())
                }
            } finally {
                thumbnail.recycle()
            }
        } finally {
            if (readable !== source) {
                readable.recycle()
            }
        }
    }

    suspend fun read(file: File): Bitmap {
        coroutineContext.ensureActive()

        val buffer = buffers.get()!!
        buffer.clear()

        DataInputStream(file.inputStream()).use {
            it.readFully(buffer.array())

            check(it.read() == -1) {
                "Invalid raw thumbnail size"
            }
        }

        coroutineContext.ensureActive()

        val bitmap = Bitmap.createBitmap(
            SIZE,
            SIZE,
            Bitmap.Config.RGB_565
        )

        try {
            check(bitmap.byteCount == BYTE_COUNT)
            bitmap.copyPixelsFromBuffer(buffer)
            return bitmap
        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
    }
}

internal class RawYearThumbnailFetcher(
    private val data: RawYearThumbnail,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): DrawableResult {
        Trace.beginSection("thumb:raw")

        try {
            val bitmap = YearThumbnailExperiment.preloadedBitmap(data.file)
                ?: RawYearThumbnailCodec.read(data.file)
            return DrawableResult(
                drawable = bitmap.toDrawable(options.context.resources),
                isSampled = true,
                dataSource = DataSource.DISK
            )
        } finally {
            Trace.endSection()
        }
    }

    class Factory : Fetcher.Factory<RawYearThumbnail> {

        override fun create(
            data: RawYearThumbnail,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return RawYearThumbnailFetcher(data, options)
        }
    }
}
