package com.myurrrjj.chronicle.core.ml

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object SemanticVectorCodec {

    fun normalize(vector: FloatArray): FloatArray {
        val out = FloatArray(vector.size)
        var sumSquares = 0.0
        for (i in vector.indices) {
            val v = vector[i]
            out[i] = v
            sumSquares += (v * v).toDouble()
        }
        val norm = sqrt(sumSquares).toFloat()
        if (norm > 1e-12f) {
            for (i in out.indices) {
                out[i] /= norm
            }
        }
        return out
    }

    fun toByteArray(vector: FloatArray): ByteArray {
        val buffer =
            ByteBuffer.allocate(vector.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (value in vector) {
            buffer.putFloat(value)
        }
        return buffer.array()
    }

    fun fromByteArray(bytes: ByteArray): FloatArray {
        val count = bytes.size / Float.SIZE_BYTES
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(count) { buffer.getFloat() }
    }

    fun dotProduct(a: FloatArray, b: FloatArray): Float {
        val size = minOf(a.size, b.size)
        var sum = 0f
        for (i in 0 until size) {
            sum += a[i] * b[i]
        }
        return sum
    }
}