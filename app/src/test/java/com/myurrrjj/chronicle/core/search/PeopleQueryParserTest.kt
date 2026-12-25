package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.domain.model.PersonCluster
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleQueryParserTest {

    private val clusters = listOf(
        PersonCluster(
            id = 1L,
            name = "Mayur",
            coverMediaId = 10L,
            coverEmbeddingId = 100L,
            mediaCount = 40
        ),
        PersonCluster(
            id = 2L,
            name = "Hiten",
            coverMediaId = 20L,
            coverEmbeddingId = 200L,
            mediaCount = 25
        ),
        PersonCluster(
            id = 3L,
            name = "Mayur Jindal",
            coverMediaId = 30L,
            coverEmbeddingId = 300L,
            mediaCount = 12
        ),
        PersonCluster(
            id = 4L,
            name = "Alex",
            coverMediaId = 40L,
            coverEmbeddingId = 400L,
            mediaCount = 18
        ),
        PersonCluster(
            id = 5L,
            name = "Alex",
            coverMediaId = 50L,
            coverEmbeddingId = 500L,
            mediaCount = 7
        ),
        PersonCluster(
            id = 6L,
            name = "May",
            coverMediaId = 60L,
            coverEmbeddingId = 600L,
            mediaCount = 9
        )
    )

    @Test
    fun singlePersonQuery() {
        val result = PeopleQueryParser.parse("Mayur", clusters)
        assertEquals(listOf(setOf(1L)), result.requiredGroups)
        assertFalse(result.exclusive)
        assertEquals("", result.residualText)
    }

    @Test
    fun exclusivePrefixAndSuffix() {
        val prefix = PeopleQueryParser.parse("only Mayur", clusters)
        assertEquals(listOf(setOf(1L)), prefix.requiredGroups)
        assertTrue(prefix.exclusive)
        assertEquals("", prefix.residualText)

        val suffix = PeopleQueryParser.parse("Mayur alone", clusters)
        assertEquals(listOf(setOf(1L)), suffix.requiredGroups)
        assertTrue(suffix.exclusive)
    }

    @Test
    fun multiPersonAndExclusivePair() {
        val pair = PeopleQueryParser.parse("Mayur and Hiten", clusters)
        assertEquals(listOf(setOf(1L), setOf(2L)), pair.requiredGroups)
        assertFalse(pair.exclusive)

        val exclusivePair = PeopleQueryParser.parse("only Mayur & Hiten", clusters)
        assertEquals(listOf(setOf(1L), setOf(2L)), exclusivePair.requiredGroups)
        assertTrue(exclusivePair.exclusive)
    }

    @Test
    fun exclusionKeywordsAndMinusSyntax() {
        val without = PeopleQueryParser.parse("Mayur without Hiten", clusters)
        assertEquals(listOf(setOf(1L)), without.requiredGroups)
        assertEquals(setOf(2L), without.excludedClusterIds)

        val minus = PeopleQueryParser.parse("Mayur -Hiten", clusters)
        assertEquals(listOf(setOf(1L)), minus.requiredGroups)
        assertEquals(setOf(2L), minus.excludedClusterIds)
    }

    @Test
    fun multiWordLongestMatchFirst() {
        val result = PeopleQueryParser.parse("only Mayur Jindal 2025", clusters)
        assertEquals(listOf(setOf(3L)), result.requiredGroups)
        assertTrue(result.exclusive)
        assertEquals("2025", result.residualText)
    }

    @Test
    fun possessiveAndWithDisambiguation() {
        val possessive = PeopleQueryParser.parse("Mayur's videos", clusters)
        assertEquals(listOf(setOf(1L)), possessive.requiredGroups)
        assertEquals("videos", possessive.residualText)

        val withPerson = PeopleQueryParser.parse("Mayur with Hiten", clusters)
        assertEquals(listOf(setOf(1L), setOf(2L)), withPerson.requiredGroups)
        assertEquals("", withPerson.residualText)

        val withObject = PeopleQueryParser.parse("Mayur with blue umbrella", clusters)
        assertEquals(listOf(setOf(1L)), withObject.requiredGroups)
        assertEquals("with blue umbrella", withObject.residualText)
    }

    @Test
    fun homonymDetectionAndDisambiguation() {
        val ambiguous = PeopleQueryParser.parse("Alex and Mayur", clusters)
        assertEquals(listOf(setOf(4L, 5L), setOf(1L)), ambiguous.requiredGroups)
        assertEquals(1, ambiguous.ambiguousMatches.size)

        val narrowed = PeopleQueryParser.parse(
            rawQuery = "Alex and Mayur",
            clusters = clusters,
            disambiguations = mapOf("alex" to 5L)
        )
        assertEquals(listOf(setOf(5L), setOf(1L)), narrowed.requiredGroups)
    }

    @Test
    fun commonWordSoftMatchVsExclusive() {
        val soft = PeopleQueryParser.parse("May", clusters)
        assertTrue(soft.isSoftCommonWordMatch)

        val strict = PeopleQueryParser.parse("only May", clusters)
        assertFalse(strict.isSoftCommonWordMatch)
        assertTrue(strict.exclusive)
    }
}