package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRegressionFixturesTest {

    @Test
    fun smallGalleryHasExactCountAndUniqueIds() {
        val withHello = SearchRegressionFixtures.smallGallery(includeHelloFilename = true)
        val withoutHello = SearchRegressionFixtures.smallGallery(includeHelloFilename = false)

        assertEquals(50, withHello.size)
        assertEquals(50, withoutHello.size)
        assertEquals(50, withHello.map { it.asset.id }.toSet().size)
        assertTrue(withHello.any { it.asset.name == "hello.jpg" })
        assertFalse(withoutHello.any { it.asset.name == "hello.jpg" })
    }

    @Test
    fun corePositivesAndHardNegativesShareDateAndNeutralFilenames() {
        val byId = SearchRegressionFixtures.coreFixtures().associateBy { it.asset.id }
        val a = byId.getValue(SearchRegressionFixtures.ID_A_MAYUR_BANANA_1)
        val c = byId.getValue(SearchRegressionFixtures.ID_C_MAYUR_INDOORS)
        val d = byId.getValue(SearchRegressionFixtures.ID_D_HITEN_BANANA)

        assertEquals(a.asset.dateAdded, c.asset.dateAdded)
        assertEquals(a.asset.dateAdded, d.asset.dateAdded)
        assertFalse(a.asset.name.contains("banana", ignoreCase = true))
        assertFalse(a.asset.name.contains("mayur", ignoreCase = true))
    }

    @Test
    fun selectionBoundaryHas101CandidatesAboveCutoffAndEligibleAtRank101() {
        val candidates = SearchRegressionFixtures.selectionBoundary101()
        val query = SearchRegressionFixtures.baseQueryVector()

        assertEquals(101, candidates.size)
        assertTrue(candidates.all { it.targetScore >= 0.22f })
        assertTrue(candidates.dropLast(1).all { it.clusterIds.isEmpty() })
        assertEquals(setOf(SearchRegressionFixtures.CLUSTER_MAYUR), candidates.last().clusterIds)

        val firstDot = SemanticVectorCodec.dotProduct(query, candidates.first().vector)
        val lastDot = SemanticVectorCodec.dotProduct(query, candidates.last().vector)
        assertEquals(candidates.first().targetScore, firstDot, 1e-5f)
        assertEquals(candidates.last().targetScore, lastDot, 1e-5f)
    }
}