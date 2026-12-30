package com.myurrrjj.chronicle.core.ml

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object SemanticVectorCodec {

    const val DIMENSIONS = SemanticModelConfig.EMBEDDING_DIM
    const val BYTE_LENGTH = DIMENSIONS * Float.SIZE_BYTES
    private const val MIN_NORM = 1e-6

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

    fun normalizeChecked(vector: FloatArray): FloatArray? {
        if (!isValid(vector)) return null
        val out = FloatArray(vector.size)
        var sumSquares = 0.0
        for (i in vector.indices) {
            val v = vector[i]
            out[i] = v
            sumSquares += v.toDouble() * v.toDouble()
        }
        val norm = sqrt(sumSquares).toFloat()
        for (i in out.indices) {
            out[i] /= norm
        }
        return out
    }

    fun isValid(vector: FloatArray): Boolean {
        if (vector.size != DIMENSIONS) return false
        var sumSquares = 0.0
        for (value in vector) {
            if (!value.isFinite()) return false
            sumSquares += value.toDouble() * value.toDouble()
        }
        val norm = sqrt(sumSquares)
        return norm.isFinite() && norm > MIN_NORM
    }

    fun encodeChecked(vector: FloatArray): ByteArray? {
        if (!isValid(vector)) return null
        return toByteArray(vector)
    }

    fun decodeChecked(bytes: ByteArray): FloatArray? {
        if (bytes.size != BYTE_LENGTH) return null
        val vector = fromByteArray(bytes)
        if (!isValid(vector)) return null
        return vector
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
        require(a.size == b.size) { "Vector sizes differ: ${a.size} and ${b.size}" }
        var sum = 0f
        for (i in a.indices) {
            sum += a[i] * b[i]
        }
        return sum
    }
}
