package com.myurrrjj.chronicle.core.ml

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SemanticVectorCodecTest {

    @Test
    fun normalizeProducesUnitLength768Vector() {
        val raw = FloatArray(768) { index -> ((index % 17) - 8) * 0.25f }
        val normalized = SemanticVectorCodec.normalize(raw)

        assertEquals(768, normalized.size)
        val selfDot = SemanticVectorCodec.dotProduct(normalized, normalized)
        assertEquals(1.0f, selfDot, 1e-5f)
    }

    @Test
    fun byteArrayRoundTripIsExact() {
        val raw = FloatArray(768) { index -> (index % 11 - 5) * 0.123f }
        val normalized = SemanticVectorCodec.normalize(raw)

        val bytes = SemanticVectorCodec.toByteArray(normalized)
        assertEquals(768 * 4, bytes.size)

        val restored = SemanticVectorCodec.fromByteArray(bytes)
        assertArrayEquals(normalized, restored, 0f)
    }

    @Test
    fun zeroVectorStaysZeroWithoutNaN() {
        val zeros = FloatArray(768) { 0f }
        val normalized = SemanticVectorCodec.normalize(zeros)
        val restored =
            SemanticVectorCodec.fromByteArray(SemanticVectorCodec.toByteArray(normalized))

        for (v in restored) {
            assertEquals(0f, v, 0f)
        }
    }
}