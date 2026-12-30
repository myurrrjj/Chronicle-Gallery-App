package com.myurrrjj.chronicle.core.search

import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.model.PersonCluster
import kotlin.math.sqrt

object SearchRegressionFixtures {

    const val CLUSTER_MAYUR = 1L
    const val CLUSTER_HITEN = 2L
    const val CLUSTER_OTHER = 3L
    const val CLUSTER_ALEX_A = 4L
    const val CLUSTER_ALEX_B = 5L
    const val CLUSTER_MAY = 6L

    const val ID_A_MAYUR_BANANA_1 = 101L
    const val ID_B_MAYUR_BANANA_2 = 102L
    const val ID_C_MAYUR_INDOORS = 103L
    const val ID_D_HITEN_BANANA = 104L
    const val ID_E_MAYUR_HITEN = 105L
    const val ID_F_MAYUR_HITEN_OTHER = 106L
    const val ID_G_MAYUR_UNASSIGNED = 107L
    const val ID_H_BLUE_UMBRELLA = 108L
    const val ID_I_HELLO_FILENAME = 109L
    const val ID_J_RECEIPT_1234 = 110L
    const val ID_K_RECEIPT_12345 = 111L
    const val ID_L_PRINTED_MAYUR = 112L
    const val ID_M_VIDEO_ZERO_MATCH = 113L
    const val ID_N_VIDEO_SPLIT_TIMES = 114L
    const val ID_O_ALEX_HOMONYM = 115L
    const val ID_P_UNREADABLE = 116L

    const val BASE_TIMESTAMP_SEC = 1_766_620_800L

    data class FixtureItem(
        val asset: MediaAsset,
        val clusterIds: Set<Long> = emptySet(),
        val hasUnassignedFace: Boolean = false,
        val faceTimestampsMs: Map<Long, Long> = emptyMap(),
        val savedVideoCheckpointMs: Long? = null
    )

    data class ScoredCandidate(
        val mediaId: Long,
        val clusterIds: Set<Long>,
        val targetScore: Float,
        val vector: FloatArray
    )

    val expectedMayurWithBananas: Set<Long> = setOf(
        ID_A_MAYUR_BANANA_1,
        ID_B_MAYUR_BANANA_2
    )

    val expectedOnlyMayur: Set<Long> = setOf(
        ID_A_MAYUR_BANANA_1,
        ID_B_MAYUR_BANANA_2,
        ID_C_MAYUR_INDOORS
    )

    val expectedMayurAndHitenPair: Set<Long> = setOf(
        ID_E_MAYUR_HITEN,
        ID_F_MAYUR_HITEN_OTHER
    )

    val expectedMayurAndHitenExclusive: Set<Long> = setOf(
        ID_E_MAYUR_HITEN
    )

    fun fixedClusters(): List<PersonCluster> = listOf(
        PersonCluster(CLUSTER_MAYUR, "Mayur", ID_A_MAYUR_BANANA_1, 1001L, 40),
        PersonCluster(CLUSTER_HITEN, "Hiten", ID_D_HITEN_BANANA, 1002L, 25),
        PersonCluster(CLUSTER_OTHER, "Riya", ID_F_MAYUR_HITEN_OTHER, 1003L, 12),
        PersonCluster(CLUSTER_ALEX_A, "Alex", ID_O_ALEX_HOMONYM, 1004L, 18),
        PersonCluster(CLUSTER_ALEX_B, "Alex", ID_O_ALEX_HOMONYM, 1005L, 7),
        PersonCluster(CLUSTER_MAY, "May", null, null, 9)
    )

    fun coreFixtures(includeHelloFilename: Boolean = true): List<FixtureItem> {
        val items = mutableListOf(
            FixtureItem(
                asset = photo(ID_A_MAYUR_BANANA_1, "IMG_0001.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR)
            ),
            FixtureItem(
                asset = photo(ID_B_MAYUR_BANANA_2, "IMG_0002.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR)
            ),
            FixtureItem(
                asset = photo(ID_C_MAYUR_INDOORS, "IMG_0003.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR)
            ),
            FixtureItem(
                asset = photo(ID_D_HITEN_BANANA, "IMG_0004.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_HITEN)
            ),
            FixtureItem(
                asset = photo(ID_E_MAYUR_HITEN, "IMG_0005.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR, CLUSTER_HITEN)
            ),
            FixtureItem(
                asset = photo(ID_F_MAYUR_HITEN_OTHER, "IMG_0006.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR, CLUSTER_HITEN, CLUSTER_OTHER)
            ),
            FixtureItem(
                asset = photo(ID_G_MAYUR_UNASSIGNED, "IMG_0007.jpg", BASE_TIMESTAMP_SEC),
                clusterIds = setOf(CLUSTER_MAYUR),
                hasUnassignedFace = true
            ),
            FixtureItem(
                asset = photo(ID_H_BLUE_UMBRELLA, "IMG_0008.jpg", BASE_TIMESTAMP_SEC)
            )
        )

        if (includeHelloFilename) {
            items.add(
                FixtureItem(
                    asset = photo(ID_I_HELLO_FILENAME, "hello.jpg", BASE_TIMESTAMP_SEC)
                )
            )
        }

        items.addAll(
            listOf(
                FixtureItem(
                    asset = photo(ID_J_RECEIPT_1234, "IMG_0010.jpg", BASE_TIMESTAMP_SEC)
                ),
                FixtureItem(
                    asset = photo(ID_K_RECEIPT_12345, "IMG_0011.jpg", BASE_TIMESTAMP_SEC)
                ),
                FixtureItem(
                    asset = photo(ID_L_PRINTED_MAYUR, "IMG_0012.jpg", BASE_TIMESTAMP_SEC)
                ),
                FixtureItem(
                    asset = video(
                        ID_M_VIDEO_ZERO_MATCH,
                        "VID_0013.mp4",
                        BASE_TIMESTAMP_SEC,
                        60_000L
                    ),
                    savedVideoCheckpointMs = 42_000L
                ),
                FixtureItem(
                    asset = video(
                        ID_N_VIDEO_SPLIT_TIMES,
                        "VID_0014.mp4",
                        BASE_TIMESTAMP_SEC,
                        60_000L
                    ),
                    clusterIds = setOf(CLUSTER_MAYUR),
                    faceTimestampsMs = mapOf(CLUSTER_MAYUR to 5_000L)
                ),
                FixtureItem(
                    asset = photo(ID_O_ALEX_HOMONYM, "IMG_0015.jpg", BASE_TIMESTAMP_SEC),
                    clusterIds = setOf(CLUSTER_ALEX_A)
                ),
                FixtureItem(
                    asset = photo(ID_P_UNREADABLE, "IMG_0016.jpg", BASE_TIMESTAMP_SEC)
                )
            )
        )

        return items
    }

    fun smallGallery(includeHelloFilename: Boolean = true): List<FixtureItem> {
        val core = coreFixtures(includeHelloFilename = includeHelloFilename)
        val neededDistractors = (50 - core.size).coerceAtLeast(0)
        val distractors = (1..neededDistractors).map { index ->
            val id = 200L + index
            FixtureItem(
                asset = photo(
                    id = id,
                    name = "IMG_${1000 + index}.jpg",
                    dateAdded = BASE_TIMESTAMP_SEC - (index * 60L)
                )
            )
        }
        return core + distractors
    }

    fun baseQueryVector(dim: Int = SemanticModelConfig.EMBEDDING_DIM): FloatArray {
        return FloatArray(dim).apply { this[0] = 1f }
    }

    fun vectorWithCosine(
        targetScore: Float,
        dim: Int = SemanticModelConfig.EMBEDDING_DIM
    ): FloatArray {
        require(targetScore in -1f..1f)
        val orthogonal =
            sqrt((1.0 - targetScore.toDouble() * targetScore.toDouble()).coerceAtLeast(0.0)).toFloat()
        return FloatArray(dim).apply {
            this[0] = targetScore
            this[1] = orthogonal
        }
    }

    fun selectionBoundary101(
        eligibleClusterId: Long = CLUSTER_MAYUR
    ): List<ScoredCandidate> {
        return (1..101).map { rank ->
            val score = 0.90f - (rank - 1) * 0.005f
            val clusters = if (rank == 101) setOf(eligibleClusterId) else emptySet()
            ScoredCandidate(
                mediaId = 1000L + rank,
                clusterIds = clusters,
                targetScore = score,
                vector = vectorWithCosine(score)
            )
        }
    }

    private fun photo(id: Long, name: String, dateAdded: Long): MediaAsset = MediaAsset(
        id = id,
        uriString = "content://media/external/images/media/$id",
        name = name,
        dateAdded = dateAdded,
        mimeType = "image/jpeg",
        size = 512_000L,
        width = 1920,
        height = 1080,
        duration = null,
        folderName = "Camera"
    )

    private fun video(id: Long, name: String, dateAdded: Long, durationMs: Long): MediaAsset =
        MediaAsset(
            id = id,
            uriString = "content://media/external/video/media/$id",
            name = name,
            dateAdded = dateAdded,
            mimeType = "video/mp4",
            size = 4_096_000L,
            width = 1920,
            height = 1080,
            duration = durationMs,
            folderName = "Camera"
        )
}