package com.myurrrjj.chronicle.core.search

object SemanticMatchPolicy {
    const val MIN_SCORE = .19f
    const val RELATIVE_RATIO = 0.70f
    const val RELATIVE_GUARD_MIN_BEST = 0.35f
    const val TOP_K = 200

    fun cutoff(
        bestScore: Float, minScore: Float = MIN_SCORE, relativeGuard: Boolean = true
    ): Float {
        if (!bestScore.isFinite()) return minScore
        val relative =
            if (relativeGuard && bestScore >= RELATIVE_GUARD_MIN_BEST) bestScore * RELATIVE_RATIO
            else 0f
        return maxOf(minScore, relative)

    }

    fun select(
        candidates: List<SemanticHit>,
        minScore: Float = MIN_SCORE,
        topK: Int = TOP_K,
        relativeGuard: Boolean = true
    ): List<SemanticHit> {
        if (candidates.isEmpty()) return emptyList()
        val ordered =
            candidates.sortedWith(compareByDescending<SemanticHit> { it.score }.thenBy { it.mediaId }
                .thenBy { it.bestTimestampMs })

        val floor = cutoff(ordered.first().score, minScore, relativeGuard)
        val kept = ArrayList<SemanticHit>(minOf(topK, ordered.size))
        for (hit in ordered) {
            if (hit.score < floor) break
            kept.add(hit)
            if (kept.size == topK) break
        }
        return kept
    }

}