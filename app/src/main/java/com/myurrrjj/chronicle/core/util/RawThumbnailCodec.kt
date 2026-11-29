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