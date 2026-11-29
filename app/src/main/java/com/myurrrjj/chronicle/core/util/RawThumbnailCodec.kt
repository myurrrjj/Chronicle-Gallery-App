package com.myurrrjj.chronicle.core.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

internal object RawThumbnailCodec {

    private val buffers = ThreadLocal.withInitial {
        mutableMapOf<Int, ByteBuffer>()
    }

    fun byteCount(size: Int): Int {
        require(
            size == ThumbnailConfig.YEAR_SIZE ||
                    size == ThumbnailConfig.MONTH_SIZE
        )

        return size * size * 2
    }

    private fun bufferFor(size: Int): ByteBuffer {
        return buffers.get()!!.getOrPut(size) {
            ByteBuffer.allocate(byteCount(size))
        }.apply {
            clear()
        }
    }

    fun write(
        source: Bitmap,
        file: File,
        size: Int
    ) {
        val readable = if (
            source.config == Bitmap.Config.HARDWARE
        ) {
            checkNotNull(
                source.copy(Bitmap.Config.ARGB_8888, false)
            )
        } else {
            source
        }

        try {
            val thumbnail = Bitmap.createBitmap(
                size,
                size,
                Bitmap.Config.RGB_565
            )

            try {
                val edge = minOf(
                    readable.width,
                    readable.height
                )

                val left = (readable.width - edge) / 2
                val top = (readable.height - edge) / 2

                Canvas(thumbnail).drawBitmap(
                    readable,
                    Rect(
                        left,
                        top,
                        left + edge,
                        top + edge
                    ),
                    Rect(0, 0, size, size),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )

                check(
                    thumbnail.byteCount == byteCount(size)
                )

                val buffer = bufferFor(size)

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

    suspend fun read(
        file: File,
        size: Int
    ): Bitmap {
        coroutineContext.ensureActive()

        val buffer = bufferFor(size)

        DataInputStream(file.inputStream()).use {
            it.readFully(buffer.array())

            check(it.read() == -1) {
                "Invalid raw thumbnail size"
            }
        }

        coroutineContext.ensureActive()

        val bitmap = Bitmap.createBitmap(
            size,
            size,
            Bitmap.Config.RGB_565
        )

        try {
            check(
                bitmap.byteCount == byteCount(size)
            )

            bitmap.copyPixelsFromBuffer(buffer)

            return bitmap

        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
    }
}