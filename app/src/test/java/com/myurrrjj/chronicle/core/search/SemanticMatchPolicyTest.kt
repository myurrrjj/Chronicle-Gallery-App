package com.myurrrjj.chronicle.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticMatchPolicyTest {

    private fun hit(mediaId: Long, score: Float, timestampMs: Long = 0L) =
        SemanticHit(mediaId = mediaId, bestTimestampMs = timestampMs, score = score)

    @Test
    fun emptyCandidatesReturnEmpty() {
        assertTrue(SemanticMatchPolicy.select(emptyList()).isEmpty())
    }

    @Test
    fun absoluteFloorDropsWeakCandidates() {
        val kept = SemanticMatchPolicy.select(
            listOf(hit(1L, 0.21f), hit(2L, 0.30f)),
            relativeGuard = false
        )
        assertEquals(listOf(2L), kept.map { it.mediaId })
    }

    @Test
    fun relativeGuardDropsNoiseBelowSeventyPercentOfBest() {
        val kept = SemanticMatchPolicy.select(
            listOf(hit(1L, 0.80f), hit(2L, 0.60f), hit(3L, 0.55f))
        )
        assertEquals(listOf(1L, 2L), kept.map { it.mediaId })
    }

    @Test
    fun relativeGuardIsOffWhenBestIsWeak() {
        val kept = SemanticMatchPolicy.select(listOf(hit(1L, 0.30f), hit(2L, 0.24f)))
        assertEquals(listOf(1L, 2L), kept.map { it.mediaId })
    }

    @Test
    fun tiesSortByMediaIdThenTimestamp() {
        val kept = SemanticMatchPolicy.select(
            listOf(
                hit(5L, 0.50f, 9_000L),
                hit(5L, 0.50f, 1_000L),
                hit(3L, 0.50f, 0L)
            ),
            relativeGuard = false
        )
        assertEquals(listOf(3L, 5L, 5L), kept.map { it.mediaId })
        assertEquals(listOf(0L, 1_000L, 9_000L), kept.map { it.bestTimestampMs })
    }

    @Test
    fun topKLimitsTheList() {
        val candidates = (1L..150L).map { hit(it, 0.90f) }
        val kept = SemanticMatchPolicy.select(candidates, topK = 100)
        assertEquals(100, kept.size)
    }
}
