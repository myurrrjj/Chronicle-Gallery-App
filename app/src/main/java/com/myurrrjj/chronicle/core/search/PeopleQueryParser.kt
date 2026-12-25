package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.domain.model.PersonCluster
import java.text.Normalizer
import java.util.Locale

data class AmbiguousPersonMatch(
    val normalizedName: String, val displayName: String, val candidates: List<PersonCluster>
)

data class ParsedPeopleQuery(
    val requiredGroups: List<Set<Long>> = emptyList(),
    val excludedClusterIds: Set<Long> = emptySet(),
    val exclusive: Boolean = false,
    val residualText: String = "",
    val ambiguousMatches: List<AmbiguousPersonMatch> = emptyList(),
    val isSoftCommonWordMatch: Boolean = false
) {
    val hasPeopleConstraint: Boolean
        get() = requiredGroups.isNotEmpty() || excludedClusterIds.isNotEmpty()
}

object PeopleQueryParser {

    private val EXCLUSIVE_PREFIX_WORDS = setOf("only", "just", "solo")
    private val EXCLUSIVE_SUFFIX_WORDS = setOf("only", "alone", "solo")
    private val EXCLUSION_WORDS = setOf("without", "not", "minus", "except")
    private val CONNECTOR_WORDS = setOf("and", "&", "+")

    private val COMMON_WORDS = setOf(
        "january",
        "february",
        "march",
        "april",
        "may",
        "june",
        "july",
        "august",
        "september",
        "october",
        "november",
        "december",
        "summer",
        "winter",
        "autumn",
        "spring",
        "rose",
        "lily",
        "iris",
        "daisy",
        "violet",
        "ivy",
        "fern",
        "ash",
        "sky",
        "sunny",
        "rain",
        "storm",
        "snow",
        "cloud",
        "star",
        "moon",
        "river",
        "lake",
        "ocean",
        "beach",
        "forest",
        "park",
        "hill",
        "cliff",
        "photo",
        "photos",
        "video",
        "videos",
        "image",
        "images",
        "favorite",
        "favorites",
        "favourite",
        "favourites",
        "camera",
        "screenshot"
    )

    private val TOKEN_SPLIT_REGEX = Regex("""[^\p{L}\p{N}&+\-']+""")
    private val DATE_TOKEN_REGEX =
        Regex("""^(?:[0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{1,2}/[0-9]{1,2}/[0-9]{4})$""")

    fun parse(
        rawQuery: String,
        clusters: List<PersonCluster>,
        disambiguations: Map<String, Long> = emptyMap()
    ): ParsedPeopleQuery {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ParsedPeopleQuery()

        val namedClusters = clusters.filter { it.name.isNotBlank() }
        if (namedClusters.isEmpty()) {
            return ParsedPeopleQuery(residualText = trimmed)
        }

        val clustersByNormalizedName = linkedMapOf<String, MutableList<PersonCluster>>()
        var maxNameTokens = 1

        for (cluster in namedClusters) {
            val normalized = normalizeName(cluster.name)
            if (normalized.isEmpty()) continue
            val tokenCount = normalized.split(' ').size
            if (tokenCount > maxNameTokens) maxNameTokens = tokenCount
            clustersByNormalizedName.getOrPut(normalized) { mutableListOf() }.add(cluster)
        }

        if (clustersByNormalizedName.isEmpty()) {
            return ParsedPeopleQuery(residualText = trimmed)
        }

        val rawTokens = tokenize(trimmed)
        if (rawTokens.isEmpty()) return ParsedPeopleQuery(residualText = trimmed)

        val requiredGroups = mutableListOf<Set<Long>>()
        val excludedIds = linkedSetOf<Long>()
        val ambiguousByKey = linkedMapOf<String, AmbiguousPersonMatch>()
        val residualTokens = mutableListOf<String>()
        var exclusive = false
        var matchedNameCount = 0
        var lastMatchedNormalizedName: String? = null
        var sawExclusionModifier = false

        var index = 0
        var pendingExclude = false
        var pendingExclusivePrefix = false

        while (index < rawTokens.size) {
            val token = rawTokens[index]
            val lower = token.lowercase(Locale.ROOT)

            if (DATE_TOKEN_REGEX.matches(lower)) {
                residualTokens.add(token)
                pendingExclude = false
                pendingExclusivePrefix = false
                index++
                continue
            }

            if (lower.startsWith("-") && lower.length > 1) {
                val stripped = stripPossessive(lower.substring(1))
                val negClusters = clustersByNormalizedName[stripped]
                if (negClusters != null) {
                    val chosen = resolveIds(stripped, negClusters, disambiguations, ambiguousByKey)
                    excludedIds.addAll(chosen)
                    sawExclusionModifier = true
                    index++
                    continue
                }
            }

            if (lower in EXCLUSION_WORDS) {
                val nextMatch = findLongestNameMatch(
                    rawTokens,
                    index + 1,
                    maxNameTokens,
                    clustersByNormalizedName
                )
                if (nextMatch != null) {
                    pendingExclude = true
                    sawExclusionModifier = true
                    index++
                    continue
                }
            }

            if (lower in EXCLUSIVE_PREFIX_WORDS) {
                val lookahead = findLongestNameMatch(
                    rawTokens,
                    index + 1,
                    maxNameTokens,
                    clustersByNormalizedName
                )
                if (lookahead != null) {
                    exclusive = true
                    pendingExclusivePrefix = true
                    index++
                    continue
                }
            }

            if (lower in EXCLUSIVE_SUFFIX_WORDS && matchedNameCount > 0) {
                exclusive = true
                index++
                continue
            }

            if (lower in CONNECTOR_WORDS) {
                val nextIsPerson = findLongestNameMatch(
                    rawTokens,
                    index + 1,
                    maxNameTokens,
                    clustersByNormalizedName
                ) != null
                val nextIsNegated =
                    index + 1 < rawTokens.size && rawTokens[index + 1].lowercase(Locale.ROOT) in EXCLUSION_WORDS
                if (matchedNameCount > 0 && (nextIsPerson || nextIsNegated)) {
                    index++
                    continue
                }
            }

            if (lower == "with") {
                val nextIsPerson = findLongestNameMatch(
                    rawTokens,
                    index + 1,
                    maxNameTokens,
                    clustersByNormalizedName
                ) != null
                if (matchedNameCount > 0 && nextIsPerson) {
                    index++
                    continue
                }
            }

            val nameMatch =
                findLongestNameMatch(rawTokens, index, maxNameTokens, clustersByNormalizedName)
            if (nameMatch != null) {
                val chosenIds = resolveIds(
                    normalizedName = nameMatch.normalizedName,
                    candidates = nameMatch.clusters,
                    disambiguations = disambiguations,
                    ambiguousByKey = ambiguousByKey
                )
                if (pendingExclude) {
                    excludedIds.addAll(chosenIds)
                    pendingExclude = false
                } else {
                    if (requiredGroups.none { it == chosenIds }) {
                        requiredGroups.add(chosenIds)
                    }
                    matchedNameCount++
                    lastMatchedNormalizedName = nameMatch.normalizedName
                }
                pendingExclusivePrefix = false
                index += nameMatch.tokenSpan
                continue
            }

            if (pendingExclusivePrefix) {
                exclusive = false
                pendingExclusivePrefix = false
            }
            pendingExclude = false
            residualTokens.add(token)
            index++
        }

        val residualText = residualTokens.joinToString(" ").trim()

        val isSoftCommonWord =
            matchedNameCount == 1 && !exclusive && !sawExclusionModifier && residualText.isEmpty() && lastMatchedNormalizedName != null && lastMatchedNormalizedName in COMMON_WORDS && lastMatchedNormalizedName !in disambiguations

        return ParsedPeopleQuery(
            requiredGroups = requiredGroups,
            excludedClusterIds = excludedIds,
            exclusive = exclusive && requiredGroups.isNotEmpty(),
            residualText = residualText,
            ambiguousMatches = ambiguousByKey.values.toList(),
            isSoftCommonWordMatch = isSoftCommonWord
        )
    }

    private data class NameMatch(
        val normalizedName: String, val clusters: List<PersonCluster>, val tokenSpan: Int
    )

    private fun findLongestNameMatch(
        tokens: List<String>,
        startIndex: Int,
        maxSpan: Int,
        lookup: Map<String, List<PersonCluster>>
    ): NameMatch? {
        if (startIndex >= tokens.size) return null
        val upperSpan = minOf(maxSpan, tokens.size - startIndex)
        for (span in upperSpan downTo 1) {
            val candidate = buildString {
                for (offset in 0 until span) {
                    if (offset > 0) append(' ')
                    val raw = tokens[startIndex + offset].lowercase(Locale.ROOT)
                    append(if (offset == span - 1) stripPossessive(raw) else raw)
                }
            }
            val matched = lookup[candidate]
            if (matched != null) {
                return NameMatch(
                    normalizedName = candidate, clusters = matched, tokenSpan = span
                )
            }
        }
        return null
    }

    private fun resolveIds(
        normalizedName: String,
        candidates: List<PersonCluster>,
        disambiguations: Map<String, Long>,
        ambiguousByKey: MutableMap<String, AmbiguousPersonMatch>
    ): Set<Long> {
        val chosenClusterId = disambiguations[normalizedName]
        if (chosenClusterId != null && candidates.any { it.id == chosenClusterId }) {
            if (candidates.size > 1) {
                ambiguousByKey[normalizedName] = AmbiguousPersonMatch(
                    normalizedName = normalizedName,
                    displayName = candidates.first().name.trim(),
                    candidates = candidates
                )
            }
            return setOf(chosenClusterId)
        }
        if (candidates.size > 1) {
            ambiguousByKey[normalizedName] = AmbiguousPersonMatch(
                normalizedName = normalizedName,
                displayName = candidates.first().name.trim(),
                candidates = candidates
            )
        }
        return candidates.map { it.id }.toSet()
    }

    private fun tokenize(input: String): List<String> {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFKC).replace('\u2019', '\'')
            .replace('\u2018', '\'')
        val result = mutableListOf<String>()
        for (part in normalized.split(Regex("\\s+"))) {
            if (part.isEmpty()) continue
            if (DATE_TOKEN_REGEX.matches(part)) {
                result.add(part)
                continue
            }
            val subTokens = part.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
            result.addAll(subTokens)
        }
        return result
    }

    fun normalizeName(raw: String): String {
        val normalized = Normalizer.normalize(raw, Normalizer.Form.NFKC).replace('\u2019', '\'')
            .replace('\u2018', '\'').lowercase(Locale.ROOT)
        return normalized.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun stripPossessive(token: String): String {
        return when {
            token.endsWith("'s") && token.length > 2 -> token.dropLast(2)
            token.endsWith("'") && token.length > 1 -> token.dropLast(1)
            else -> token
        }
    }
}