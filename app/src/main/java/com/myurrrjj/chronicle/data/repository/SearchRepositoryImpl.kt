package com.myurrrjj.chronicle.data.repository

import androidx.room.withTransaction
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.search.SemanticHit
import com.myurrrjj.chronicle.core.search.SemanticVectorStore
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import com.myurrrjj.chronicle.data.local.GalleryDatabase
import com.myurrrjj.chronicle.data.local.dao.FaceDao
import com.myurrrjj.chronicle.data.local.dao.SearchDao
import com.myurrrjj.chronicle.data.local.entity.SearchIndexEntity
import com.myurrrjj.chronicle.data.local.entity.SearchIndexFingerprintEntity
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.repository.PeopleSearchRequest
import com.myurrrjj.chronicle.domain.repository.SEARCH_INDEX_FORMAT_VERSION
import com.myurrrjj.chronicle.domain.repository.SearchRepository
import com.myurrrjj.chronicle.domain.repository.SearchResultItem
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

class SearchRepositoryImpl @Inject constructor(
    private val searchDao: SearchDao,
    private val faceDao: FaceDao,
    private val database: GalleryDatabase,
    private val semanticEmbedder: SemanticEmbedder,
    private val semanticVectorStore: SemanticVectorStore,
    private val settingsRepository: SettingsRepository,
    private val executionGate: MlExecutionGate
) : SearchRepository {

    private val syncMutex = Mutex()

    private data class CachedQueryVector(
        val query: String, val generation: Long, val vector: FloatArray
    )

    private val cacheMutex = Mutex()
    private var cachedQueryVector: CachedQueryVector? = null

    override suspend fun syncSearchIndex(
        mediaList: List<MediaAsset>, favouriteIds: Set<Long>
    ): Flow<Float> = flow {

        emit(0f)

        syncMutex.withLock {
            val zoneId = ZoneId.systemDefault()
            val locale = Locale.getDefault(Locale.Category.FORMAT)
            val dateFormatter = DateTimeFormatter.ofPattern(DATE_PATTERN, locale)

            val peopleByMediaId: Map<Long, List<String>> = faceDao.getAllMediaPersonLabels()
                .groupBy(keySelector = { it.mediaId }, valueTransform = { it.personLabel.trim() })
                .mapValues { (_, labels) ->
                    labels.filter { it.isNotEmpty() }.distinct().sorted()
                }

            val currentMedia = mediaList.associateBy { it.id }
            val currentFingerprints = HashMap<Long, Long>(currentMedia.size)

            for ((mediaId, media) in currentMedia) {
                currentCoroutineContext().ensureActive()

                currentFingerprints[mediaId] = mediaFingerprint(
                    media = media,
                    isFavourite = mediaId in favouriteIds,
                    personLabels = peopleByMediaId[mediaId].orEmpty(),
                    zoneId = zoneId,
                    locale = locale
                )
            }

            database.withTransaction {

                val savedFingerprints =
                    searchDao.getAllFingerprints().associate { it.mediaId to it.fingerprint }

                val indexedRows = searchDao.getIndexRowRefs()
                val indexedRowsByMediaId = indexedRows.associateBy { it.mediaId }

                val needsReset =
                    indexedRows.size != indexedRowsByMediaId.size || indexedRowsByMediaId.keys != savedFingerprints.keys

                if (needsReset) {
                    searchDao.clearIndex()
                    searchDao.clearFingerprints()
                }

                val previousFingerprints = if (needsReset) emptyMap() else savedFingerprints
                val previousIndexRows = if (needsReset) emptyMap() else indexedRowsByMediaId

                val removedMediaIds =
                    previousFingerprints.keys.filterNot { it in currentFingerprints }

                val changedMedia = currentMedia.values.filter { media ->
                    previousFingerprints[media.id] != currentFingerprints.getValue(media.id)
                }

                val obsoleteRowIds =
                    (removedMediaIds + changedMedia.map { it.id }).mapNotNull { mediaId ->
                        previousIndexRows[mediaId]?.rowId
                    }

                for (batch in obsoleteRowIds.chunked(CHUNK_SIZE)) {
                    currentCoroutineContext().ensureActive()
                    searchDao.deleteIndexRowsByRowIds(batch)
                }

                for (batch in removedMediaIds.chunked(CHUNK_SIZE)) {
                    currentCoroutineContext().ensureActive()
                    searchDao.deleteFingerprintsByMediaIds(batch)
                }

                for (batch in changedMedia.chunked(CHUNK_SIZE)) {
                    currentCoroutineContext().ensureActive()

                    val indexRows = batch.map { media ->
                        media.toIndexRow(
                            favouriteIds = favouriteIds,
                            personLabels = peopleByMediaId[media.id].orEmpty(),
                            dateFormatter = dateFormatter,
                            zoneId = zoneId
                        )
                    }

                    val fingerprints = batch.map { media ->
                        SearchIndexFingerprintEntity(
                            mediaId = media.id, fingerprint = currentFingerprints.getValue(media.id)
                        )
                    }

                    searchDao.insertAll(indexRows)
                    searchDao.upsertFingerprints(fingerprints)
                }
            }
        }

        emit(1f)
    }.flowOn(Dispatchers.IO)

    override suspend fun searchMediaIds(query: String): List<Long> = withContext(Dispatchers.IO) {
        val matchQuery = buildPrefixMatchQuery(query)
        if (matchQuery.isBlank()) emptyList() else searchDao.searchMediaIds(matchQuery)
    }

    override suspend fun searchMedia(request: PeopleSearchRequest): List<SearchResultItem> =
        executionGate.withForegroundSearch {
            searchMediaInternal(request)
        }

    private suspend fun searchMediaInternal(
        request: PeopleSearchRequest
    ): List<SearchResultItem> = withContext(Dispatchers.IO) {
        val textQuery = request.residualText.ifBlank { request.rawQuery }
        val semanticActive = textQuery.isNotBlank() && isSemanticReady()

        if (request.isSoftCommonWordMatch) {
            val peopleIds = resolvePeopleMediaIds(request)
            val lexicalIds = searchMediaIds(request.rawQuery)
            val semantic = semanticHits(request.rawQuery, semanticActive, null)
            val fused = fuse(lexicalIds, semantic)
            val peopleItems = peopleIds.map { SearchResultItem(it) }
            return@withContext (fused + peopleItems).distinctBy { it.mediaId }
        }

        if (!request.hasPeopleFilter) {
            if (textQuery.isBlank()) return@withContext emptyList()
            val lexicalIds = searchMediaIds(textQuery)
            val semantic = semanticHits(textQuery, semanticActive, null)
            return@withContext fuse(lexicalIds, semantic)
        }

        val peopleIds = resolvePeopleMediaIds(request)

        if (request.requiredGroups.isNotEmpty() && peopleIds.isEmpty()) {
            return@withContext emptyList()
        }

        if (request.residualText.isBlank()) {
            return@withContext peopleIds.map { SearchResultItem(it) }
        }

        val lexicalIds = searchMediaIds(request.residualText).filter { it in peopleIds }
        val semantic = semanticHits(request.residualText, semanticActive, peopleIds)
        fuse(lexicalIds, semantic)
    }


    override suspend fun searchMediaIds(request: PeopleSearchRequest): List<Long> =
        searchMedia(request).map { it.mediaId }

    private suspend fun isSemanticReady(): Boolean =
        semanticEmbedder.isModelReady() && settingsRepository.settings.first().semanticSearchEnabled

    private suspend fun semanticHits(
        query: String, active: Boolean, eligibleMediaIds: Set<Long>?
    ): List<SemanticHit> {
        if (!active) return emptyList()
        val vector = queryVector(query) ?: return emptyList()
        return semanticVectorStore.search(vector, eligibleMediaIds = eligibleMediaIds)
    }

    private suspend fun queryVector(query: String): FloatArray? {
        val generation = settingsRepository.settings.first().semanticGeneration
        cacheMutex.withLock {
            val cached = cachedQueryVector
            if (cached != null && cached.query == query && cached.generation == generation) {
                return cached.vector
            }
        }
        val vector = semanticEmbedder.embedText(query) ?: return null
        cacheMutex.withLock {
            cachedQueryVector = CachedQueryVector(query, generation, vector)
        }
        return vector
    }


    private fun fuse(
        lexicalIds: List<Long>, semantic: List<SemanticHit>
    ): List<SearchResultItem> {
        val scores = HashMap<Long, Double>()
        val timestamps = HashMap<Long, Long>()

        lexicalIds.forEachIndexed { index, mediaId ->
            scores[mediaId] = (scores[mediaId] ?: 0.0) + 1.0 / (RRF_K + index + 1)
        }

        semantic.forEachIndexed { index, hit ->
            scores[hit.mediaId] = (scores[hit.mediaId] ?: 0.0) + 1.0 / (RRF_K + index + 1)
            if (hit.bestTimestampMs > 0L) timestamps[hit.mediaId] = hit.bestTimestampMs
        }

        return scores.entries.sortedByDescending { it.value }.map { entry ->
            SearchResultItem(
                mediaId = entry.key, matchedTimestampMs = timestamps[entry.key]?.takeIf { it > 0L })
        }
    }

    override fun observeIndexChanges(): Flow<Unit> {
        val structural = database.invalidationTracker.createFlow(
            "search_index_fingerprints",
            "face_clusters",
            "media_person"
        ).map { }

        val semantic = database.invalidationTracker.createFlow("semantic_embeddings")
            .map { }
            .throttleEmissions(SEMANTIC_INVALIDATION_THROTTLE_MS)

        return merge(structural, semantic)
    }

    private fun Flow<Unit>.throttleEmissions(periodMs: Long): Flow<Unit> = flow {
        var lastEmitNanos = Long.MIN_VALUE
        collect {
            val now = System.nanoTime()
            if (lastEmitNanos == Long.MIN_VALUE || now - lastEmitNanos >= periodMs * 1_000_000L) {
                lastEmitNanos = now
                emit(Unit)
            }
        }
    }


    private suspend fun resolvePeopleMediaIds(request: PeopleSearchRequest): Set<Long> {
        if (request.requiredGroups.isEmpty()) {
            if (request.excludedClusterIds.isEmpty()) return emptySet()
            val excludedMedia =
                faceDao.getMediaIdsForAnyCluster(request.excludedClusterIds.toList()).toSet()
            val allIndexed = searchDao.getIndexRowRefs().map { it.mediaId }
            return allIndexed.filterNotTo(linkedSetOf()) { it in excludedMedia }
        }

        var candidates: MutableSet<Long>? = null
        for (group in request.requiredGroups) {
            if (group.isEmpty()) continue
            val groupMediaIds = faceDao.getMediaIdsForAnyCluster(group.toList()).toSet()
            candidates = if (candidates == null) {
                groupMediaIds.toMutableSet()
            } else {
                candidates.retainAll(groupMediaIds)
                candidates
            }
            if (candidates.isEmpty()) return emptySet()
        }

        val matched = candidates ?: return emptySet()

        if (request.excludedClusterIds.isNotEmpty()) {
            val excludedMedia =
                faceDao.getMediaIdsForAnyCluster(request.excludedClusterIds.toList()).toSet()
            matched.removeAll(excludedMedia)
            if (matched.isEmpty()) return emptySet()
        }

        if (!request.exclusive) {
            return matched
        }

        val allowedClusters = request.requiredGroups.flatten().distinct()
        val expectedClusterCount = request.requiredGroups.size
        val exclusiveIds = linkedSetOf<Long>()

        for (batch in matched.chunked(SQLITE_BIND_CHUNK)) {
            exclusiveIds.addAll(
                faceDao.filterExclusiveMediaIds(
                    candidateMediaIds = batch,
                    allowedClusterIds = allowedClusters,
                    expectedClusterCount = expectedClusterCount
                )
            )
        }

        return exclusiveIds
    }

    private fun mediaFingerprint(
        media: MediaAsset,
        isFavourite: Boolean,
        personLabels: List<String>,
        zoneId: ZoneId,
        locale: Locale
    ): Long {
        var hash = FNV_OFFSET_BASIS

        hash = hash.mix(SEARCH_INDEX_FORMAT_VERSION.toLong())
        hash = hash.mix(zoneId.id)
        hash = hash.mix(locale.toLanguageTag())

        hash = hash.mix(media.id)
        hash = hash.mix(media.name)
        hash = hash.mix(media.folderName ?: UNKNOWN_FOLDER)
        hash = hash.mix(media.dateAdded)
        hash = hash.mix(if (media.isVideo) 1L else 0L)
        hash = hash.mix(if (isFavourite) 1L else 0L)
        hash = hash.mix(personLabels.size.toLong())
        for (label in personLabels) {
            hash = hash.mix(label)
        }

        return hash
    }

    private fun MediaAsset.toIndexRow(
        favouriteIds: Set<Long>,
        personLabels: List<String>,
        dateFormatter: DateTimeFormatter,
        zoneId: ZoneId
    ): SearchIndexEntity {

        val date = Instant.ofEpochSecond(dateAdded).atZone(zoneId).toLocalDate()

        val searchableTerms = buildList {
            add(name)
            add(folderName ?: UNKNOWN_FOLDER)

            if (isVideo) {
                add("video mp4 videos")
            } else {
                add("photo image images photos")
            }

            if (id in favouriteIds) {
                add("favorite favorites favourites favourite")
            }

            for (label in personLabels) {
                add(label)
            }

            add(date.format(dateFormatter))
            add(date.toSearchDateToken())
        }.joinToString(" ").lowercase(Locale.ROOT)

        return SearchIndexEntity(
            mediaId = id, terms = searchableTerms
        )
    }

    private fun buildPrefixMatchQuery(raw: String): String {
        val tokens = mutableListOf<String>()

        for (match in QUERY_TOKEN_REGEX.findAll(raw)) {
            val token = match.value.lowercase(Locale.ROOT)

            if ('-' in token || '/' in token) {
                val date = parseSearchDate(token) ?: return ""
                tokens.add(date.toSearchDateToken())
            } else {
                tokens.add("\"${token}*\"")
            }
        }

        return tokens.joinToString(" ")
    }

    private fun Long.mix(value: Long): Long {
        var hash = this
        repeat(Long.SIZE_BYTES) { index ->
            hash = (hash xor ((value ushr (index * Byte.SIZE_BITS)) and 0xFF)) * FNV_PRIME
        }
        return hash
    }

    private fun Long.mix(value: String): Long {
        var hash = this.mix(value.length.toLong())
        for (char in value) {
            hash = (hash xor (char.code and 0xFF).toLong()) * FNV_PRIME
            hash = (hash xor ((char.code ushr 8) and 0xFF).toLong()) * FNV_PRIME
        }
        return hash
    }

    private fun LocalDate.toSearchDateToken(): String {
        return "chrondate${format(DateTimeFormatter.BASIC_ISO_DATE)}"
    }

    private fun parseSearchDate(raw: String): LocalDate? {
        return try {
            when {
                '-' in raw -> LocalDate.parse(raw)
                '/' in raw -> {
                    val parts = raw.split('/')
                    LocalDate.of(
                        parts[2].toInt(), parts[1].toInt(), parts[0].toInt()
                    )
                }

                else -> null
            }
        } catch (e: DateTimeException) {
            null
        }
    }

    private companion object {
        const val DATE_PATTERN = "MMMM yyyy d"
        const val CHUNK_SIZE = 500
        const val SQLITE_BIND_CHUNK = 400
        const val RRF_K = 60.0
        const val UNKNOWN_FOLDER = "Unknown"

        const val FNV_OFFSET_BASIS = -3750763034362895579L
        const val FNV_PRIME = 1099511628211L
        const val SEMANTIC_INVALIDATION_THROTTLE_MS = 3_000L

        val QUERY_TOKEN_REGEX = Regex(
            """(?<![\p{L}\p{N}])(?:[0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{1,2}/[0-9]{1,2}/[0-9]{4})(?![\p{L}\p{N}])|[\p{L}\p{N}]+"""
        )
    }
}