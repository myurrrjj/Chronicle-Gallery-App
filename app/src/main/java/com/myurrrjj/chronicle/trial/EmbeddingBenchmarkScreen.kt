package com.myurrrjj.chronicle.trial

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil.compose.AsyncImage
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import com.myurrrjj.chronicle.core.ml.MlCpuController
import com.myurrrjj.chronicle.core.ml.MlCpuProfile
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.VideoKeyframeExtractor
import com.myurrrjj.chronicle.core.util.BitmapLoader
import com.myurrrjj.chronicle.core.work.GalleryWorkOrchestrator
import com.myurrrjj.chronicle.core.work.MlExecutionGate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MAX_BENCH_ITEMS = 10
private const val FRAME_MAX_EDGE_PX = 512
private const val JPEG_QUALITY = 85
private const val BENCH_CACHE_DIR = "litertlm_bench_cache"
private const val DIFF_EPSILON = 1e-3
private val FRAMES_PER_VIDEO_OPTIONS = listOf(30, 60, 120)

enum class BenchPhase {
    IDLE, PREPARING, RUNNING, DONE, FAILED
}

data class BenchItem(
    val id: String,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean
)

data class ItemTiming(
    val itemId: String,
    val name: String,
    val isVideo: Boolean,
    val frames: Int,
    val totalMs: Double,
    val minMs: Double,
    val maxMs: Double,
    val meanMs: Double,
    val cosineMean: Double? = null,
    val cosineMin: Double? = null
)

data class BackendSummary(
    val backend: String,
    val threads: Int?,
    val initMs: Double,
    val warmUpMs: Double?,
    val items: List<ItemTiming>,
    val totalMs: Double,
    val frames: Int,
    val meanMs: Double
)

data class VectorComparison(
    val itemId: String,
    val name: String,
    val frames: Int,
    val identicalFrames: Int,
    val maxAbsDiff: Double,
    val meanAbsDiff: Double,
    val cosineMean: Double,
    val cosineMin: Double
)

data class CompareSummary(
    val items: List<VectorComparison>,
    val dimension: Int,
    val frames: Int,
    val identicalFrames: Int,
    val comparedValues: Long,
    val identicalValues: Long,
    val maxAbsDiff: Double,
    val meanAbsDiff: Double,
    val valuesAboveEpsilon: Long,
    val cosineMean: Double,
    val cosineMin: Double,
    val skippedFrames: Int
) {
    val allIdentical: Boolean
        get() = comparedValues > 0 && identicalValues == comparedValues
}

data class CompareResult(
    val cpuRepeat: CompareSummary? = null,
    val gpuRepeat: CompareSummary? = null,
    val cross: CompareSummary? = null
)

data class BenchmarkState(
    val items: List<BenchItem> = emptyList(),
    val modelReady: Boolean = true,
    val phase: BenchPhase = BenchPhase.IDLE,
    val progressLabel: String = "",
    val progress: Float = 0f,
    val framesPerVideo: Int = 120,
    val warmUp: Boolean = true,
    val gpuFirst: Boolean = false,
    val cpu: BackendSummary? = null,
    val gpu: BackendSummary? = null,
    val compare: CompareResult? = null,
    val searchIndexStopped: Boolean = true,
    val cpuError: String? = null,
    val gpuError: String? = null,
    val error: String? = null,
    val deviceLabel: String = ""
) {
    val isBusy: Boolean
        get() = phase == BenchPhase.PREPARING || phase == BenchPhase.RUNNING
}

@HiltViewModel
class EmbeddingBenchmarkViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val videoKeyframeExtractor: VideoKeyframeExtractor,
    private val semanticEmbedder: SemanticEmbedder,
    private val gate: MlExecutionGate,
    private val mlCpuController: MlCpuController,
    private val workManager: WorkManager
) : ViewModel() {

    private val cores = Runtime.getRuntime().availableProcessors()
    private val profile = MlCpuProfile.superBoost(cores)
    private var job: Job? = null

    private val _state = MutableStateFlow(BenchmarkState())
    val state: StateFlow<BenchmarkState> = _state.asStateFlow()

    init {
        _state.update {
            it.copy(
                modelReady = SemanticModelConfig.isModelDownloaded(context),
                deviceLabel = "$cores cores · ${profile.maxThreads} threads · no pacing · no slice cap · model ${SemanticModelConfig.APPROX_MODEL_SIZE_MB} MB"
            )
        }
    }

    fun addUris(uris: List<Uri>) {
        val current = _state.value
        if (uris.isEmpty() || current.isBusy) return
        val existing = current.items.map { it.id }.toSet()
        val room = (MAX_BENCH_ITEMS - current.items.size).coerceAtLeast(0)
        val candidates = uris.asSequence()
            .distinctBy { it.toString() }
            .filter { it.toString() !in existing }
            .take(room)
            .toList()
        if (candidates.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                candidates.map { uri ->
                    BenchItem(
                        id = uri.toString(),
                        uri = uri,
                        name = resolveDisplayName(uri),
                        isVideo = context.contentResolver.getType(uri)?.startsWith("video") == true
                    )
                }
            }
            _state.update { state ->
                val known = state.items.map { it.id }.toSet()
                val fresh = added.filter { it.id !in known }
                if (fresh.isEmpty()) {
                    state
                } else {
                    state.copy(
                        items = state.items + fresh,
                        phase = BenchPhase.IDLE,
                        cpu = null,
                        gpu = null,
                        compare = null,
                        cpuError = null,
                        gpuError = null,
                        error = null,
                        progress = 0f,
                        progressLabel = ""
                    )
                }
            }
        }
    }

    fun removeItem(id: String) {
        if (_state.value.isBusy) return
        _state.update {
            it.copy(
                items = it.items.filterNot { item -> item.id == id },
                phase = BenchPhase.IDLE,
                cpu = null,
                gpu = null,
                compare = null,
                cpuError = null,
                gpuError = null,
                error = null,
                progress = 0f,
                progressLabel = ""
            )
        }
    }

    fun clearItems() {
        if (_state.value.isBusy) return
        _state.update {
            it.copy(
                items = emptyList(),
                phase = BenchPhase.IDLE,
                cpu = null,
                gpu = null,
                compare = null,
                cpuError = null,
                gpuError = null,
                error = null,
                progress = 0f,
                progressLabel = ""
            )
        }
    }

    fun setFramesPerVideo(value: Int) {
        if (_state.value.isBusy) return
        _state.update { it.copy(framesPerVideo = value) }
    }

    fun setWarmUp(value: Boolean) {
        if (_state.value.isBusy) return
        _state.update { it.copy(warmUp = value) }
    }

    fun setGpuFirst(value: Boolean) {
        if (_state.value.isBusy) return
        _state.update { it.copy(gpuFirst = value) }
    }

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun run() = launchRun(compare = false)

    fun runCompare() = launchRun(compare = true)

    private fun launchRun(compare: Boolean) {
        val snapshot = _state.value
        if (snapshot.items.isEmpty() || !snapshot.modelReady || snapshot.isBusy) return

        job = viewModelScope.launch {
            try {
                _state.update {
                    it.copy(
                        phase = BenchPhase.PREPARING,
                        error = null,
                        cpu = null,
                        gpu = null,
                        compare = null,
                        cpuError = null,
                        gpuError = null,
                        progress = 0f,
                        progressLabel = "Preparing frames…"
                    )
                }

                val items = snapshot.items
                val frameCap = snapshot.framesPerVideo
                val framesByItem = LinkedHashMap<String, List<ByteArray>>()

                items.forEachIndexed { index, item ->
                    setProgress(
                        "Preparing ${item.name} (${index + 1} of ${items.size})",
                        0.2f * index / items.size
                    )
                    framesByItem[item.id] = withContext(Dispatchers.IO) {
                        prepareItem(item, frameCap)
                    }
                }

                if (framesByItem.values.sumOf { it.size } == 0) {
                    _state.update {
                        it.copy(
                            phase = BenchPhase.FAILED,
                            error = "None of the selected items could be read."
                        )
                    }
                    return@launch
                }

                try {
                    quiesceBackgroundWork()

                    gate.withHeavyMlLock {
                        val searchIndexStopped = stopSearchIndexing()
                        semanticEmbedder.close()
                        _state.update { it.copy(phase = BenchPhase.RUNNING) }

                        val gpuFirst = _state.value.gpuFirst
                        val warmUp = _state.value.warmUp

                        val repeatPasses = if (compare) 2 else 1
                        val first: PassOutcome
                        val second: PassOutcome
                        if (gpuFirst) {
                            first = runPass(
                                "GPU",
                                true,
                                items,
                                framesByItem,
                                warmUp,
                                repeatPasses,
                                0.2f,
                                0.4f
                            )
                            second = runPass(
                                "CPU",
                                false,
                                items,
                                framesByItem,
                                warmUp,
                                repeatPasses,
                                0.6f,
                                0.4f
                            )
                        } else {
                            first = runPass(
                                "CPU",
                                false,
                                items,
                                framesByItem,
                                warmUp,
                                repeatPasses,
                                0.2f,
                                0.4f
                            )
                            second = runPass(
                                "GPU",
                                true,
                                items,
                                framesByItem,
                                warmUp,
                                repeatPasses,
                                0.6f,
                                0.4f
                            )
                        }

                        val cpuOutcome = if (gpuFirst) second else first
                        val gpuOutcome = if (gpuFirst) first else second
                        val cpuPasses = cpuOutcome.vectorPasses
                        val gpuPasses = gpuOutcome.vectorPasses
                        val gpuResult = if (cpuPasses.isNotEmpty() && gpuPasses.isNotEmpty()) {
                            gpuOutcome.result?.let {
                                attachCosine(it, cpuPasses.first(), gpuPasses.first())
                            }
                        } else {
                            gpuOutcome.result
                        }
                        val comparison = if (compare) {
                            CompareResult(
                                cpuRepeat = if (cpuPasses.size > 1) {
                                    compareVectors(items, framesByItem, cpuPasses[0], cpuPasses[1])
                                } else {
                                    null
                                },
                                gpuRepeat = if (gpuPasses.size > 1) {
                                    compareVectors(items, framesByItem, gpuPasses[0], gpuPasses[1])
                                } else {
                                    null
                                },
                                cross = if (cpuPasses.isNotEmpty() && gpuPasses.isNotEmpty()) {
                                    compareVectors(items, framesByItem, cpuPasses[0], gpuPasses[0])
                                } else {
                                    null
                                }
                            )
                        } else {
                            null
                        }

                        _state.update {
                            it.copy(
                                phase = BenchPhase.DONE,
                                cpu = cpuOutcome.result,
                                gpu = gpuResult,
                                compare = comparison,
                                searchIndexStopped = searchIndexStopped,
                                cpuError = cpuOutcome.error,
                                gpuError = gpuOutcome.error,
                                progress = 1f,
                                progressLabel = "Finished"
                            )
                        }
                    }
                } finally {
                    gate.clearPreempt()
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(phase = BenchPhase.IDLE, progress = 0f, progressLabel = "Cancelled")
                }
                throw e
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        phase = BenchPhase.FAILED,
                        error = t.javaClass.simpleName + ": " + (t.message ?: "no message")
                    )
                }
            }
        }
    }

    private suspend fun quiesceBackgroundWork() {
        setProgress("Stopping background tasks…", 0.2f)
        gate.requestPreempt()
        workManager.cancelUniqueWork(GalleryWorkOrchestrator.LANE_INDEX_AUTO).result.await()
        workManager.cancelUniqueWork(GalleryWorkOrchestrator.LANE_BACKGROUND_CACHE).result.await()
        workManager.cancelUniqueWork(GalleryWorkOrchestrator.LANE_FAST_METADATA).result.await()
    }

    private suspend fun stopSearchIndexing(): Boolean {
        workManager.cancelUniqueWork(GalleryWorkOrchestrator.LANE_FAST_METADATA).result.await()
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val running = workManager
                .getWorkInfosForUniqueWork(GalleryWorkOrchestrator.LANE_FAST_METADATA)
                .await()
                .any { it.state == WorkInfo.State.RUNNING }
            if (!running) return true
            setProgress("Waiting for the search index to stop…", 0.2f)
            delay(150)
        }
        return false
    }

    private class PassOutcome(
        val result: BackendSummary?,
        val vectorPasses: List<Map<String, FloatArray>>,
        val error: String?
    )

    private suspend fun runPass(
        backendName: String,
        useGpu: Boolean,
        items: List<BenchItem>,
        framesByItem: Map<String, List<ByteArray>>,
        warmUp: Boolean,
        repeatPasses: Int,
        progressBase: Float,
        progressSpan: Float
    ): PassOutcome = withContext(mlCpuController.mlBackgroundDispatcher) {
        val options = EmbeddingOptions(normalize = true)
        val vectorPasses = mutableListOf<Map<String, FloatArray>>()
        var engine: EmbeddingEngine? = null
        var result: BackendSummary? = null
        var error: String? = null

        try {
            val initStart = System.nanoTime()
            val created = createEngine(useGpu)
            engine = created
            val initMs = (System.nanoTime() - initStart) / 1_000_000.0

            var warmUpMs: Double? = null
            val firstFrame = items.firstNotNullOfOrNull { framesByItem[it.id]?.firstOrNull() }
            if (warmUp && firstFrame != null) {
                val warmStart = System.nanoTime()
                created.computeEmbedding(listOf(InputData.Image(firstFrame)), options)
                warmUpMs = (System.nanoTime() - warmStart) / 1_000_000.0
            }

            val totalFrames = framesByItem.values.sumOf { it.size }.coerceAtLeast(1)
            val totalRuns = totalFrames * repeatPasses
            var doneFrames = 0
            val timings = mutableListOf<ItemTiming>()

            for (repeat in 0 until repeatPasses) {
                val vectors = HashMap<String, FloatArray>()
                vectorPasses.add(vectors)

                for (item in items) {
                    currentCoroutineContext().ensureActive()
                    val frames = framesByItem[item.id].orEmpty()
                    if (frames.isEmpty()) continue

                    val perFrame = ArrayList<Double>(frames.size)
                    for ((index, frame) in frames.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        val start = System.nanoTime()
                        val vector = created.computeEmbedding(
                            listOf(InputData.Image(frame)),
                            options
                        ).embedding
                        val elapsed = (System.nanoTime() - start) / 1_000_000.0
                        if (repeat == 0) perFrame.add(elapsed)
                        if (vector.isNotEmpty()) {
                            vectors["${item.id}#$index"] = vector
                        }
                        doneFrames++
                        setProgress(
                            if (repeat == 0) {
                                "$backendName · ${item.name} · frame ${index + 1} of ${frames.size}"
                            } else {
                                "$backendName · run ${repeat + 1} · ${item.name} · frame ${index + 1} of ${frames.size}"
                            },
                            progressBase + progressSpan * (doneFrames.toFloat() / totalRuns)
                        )
                    }

                    if (repeat == 0) {
                        timings.add(
                            ItemTiming(
                                itemId = item.id,
                                name = item.name,
                                isVideo = item.isVideo,
                                frames = perFrame.size,
                                totalMs = perFrame.sum(),
                                minMs = perFrame.min(),
                                maxMs = perFrame.max(),
                                meanMs = perFrame.average()
                            )
                        )
                    }
                }
            }

            val totalMs = timings.sumOf { it.totalMs }
            val frameCount = timings.sumOf { it.frames }

            result = BackendSummary(
                backend = backendName,
                threads = if (useGpu) null else profile.maxThreads,
                initMs = initMs,
                warmUpMs = warmUpMs,
                items = timings,
                totalMs = totalMs,
                frames = frameCount,
                meanMs = if (frameCount > 0) totalMs / frameCount else 0.0
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            error = t.javaClass.simpleName + ": " + (t.message ?: "no message")
        } finally {
            runCatching { engine?.close() }
        }

        PassOutcome(result = result, vectorPasses = vectorPasses, error = error)
    }

    private fun createEngine(useGpu: Boolean): EmbeddingEngine {
        val cacheDir = File(context.cacheDir, BENCH_CACHE_DIR).apply { mkdirs() }.absolutePath
        val config = EmbeddingEngineConfig(
            modelPath = SemanticModelConfig.modelFile(context).absolutePath,
            backend = if (useGpu) Backend.GPU() else Backend.CPU(threadCount = profile.maxThreads),
            visionBackend = if (useGpu) Backend.GPU() else Backend.CPU(),
            cacheDir = cacheDir
        )
        val engine = EmbeddingEngine(config)
        try {
            engine.initialize()
        } catch (t: Throwable) {
            runCatching { engine.close() }
            throw t
        }
        return engine
    }

    private fun attachCosine(
        gpu: BackendSummary,
        cpuVectors: Map<String, FloatArray>,
        gpuVectors: Map<String, FloatArray>
    ): BackendSummary {
        val updated = gpu.items.map { item ->
            val cosines = (0 until item.frames).mapNotNull { index ->
                val key = "${item.itemId}#$index"
                val a = cpuVectors[key]
                val b = gpuVectors[key]
                if (a != null && b != null && a.size == b.size) cosine(a, b) else null
            }
            if (cosines.isEmpty()) item else item.copy(
                cosineMean = cosines.average(),
                cosineMin = cosines.min()
            )
        }
        return gpu.copy(items = updated)
    }

    private fun compareVectors(
        items: List<BenchItem>,
        framesByItem: Map<String, List<ByteArray>>,
        cpuVectors: Map<String, FloatArray>,
        gpuVectors: Map<String, FloatArray>
    ): CompareSummary? {
        var dimension = 0
        var framesCompared = 0
        var identicalFrames = 0
        var comparedValues = 0L
        var identicalValues = 0L
        var sumAbs = 0.0
        var maxAbs = 0.0
        var valuesAboveEpsilon = 0L
        var skippedFrames = 0
        val cosines = mutableListOf<Double>()
        val perItem = mutableListOf<VectorComparison>()

        for (item in items) {
            val frames = framesByItem[item.id].orEmpty()
            var itemFrames = 0
            var itemIdenticalFrames = 0
            var itemMaxAbs = 0.0
            var itemSumAbs = 0.0
            var itemValues = 0L
            var itemCosSum = 0.0
            var itemCosMin = Double.NaN

            for (index in frames.indices) {
                val key = "${item.id}#$index"
                val a = cpuVectors[key]
                val b = gpuVectors[key]
                if (a == null || b == null || a.isEmpty() || a.size != b.size) {
                    skippedFrames++
                    continue
                }

                if (dimension == 0) dimension = a.size
                var frameIdentical = true
                var frameMax = 0.0

                for (i in a.indices) {
                    val x = a[i]
                    val y = b[i]
                    val diff = abs(x.toDouble() - y.toDouble())
                    if (x.toRawBits() == y.toRawBits()) {
                        identicalValues++
                    } else {
                        frameIdentical = false
                    }
                    if (diff > frameMax) frameMax = diff
                    if (diff > DIFF_EPSILON) valuesAboveEpsilon++
                    itemSumAbs += diff
                    itemValues++
                }

                itemFrames++
                framesCompared++
                comparedValues += a.size
                if (frameIdentical) {
                    itemIdenticalFrames++
                    identicalFrames++
                }
                if (frameMax > itemMaxAbs) itemMaxAbs = frameMax
                if (frameMax > maxAbs) maxAbs = frameMax

                val frameCosine = cosine(a, b)
                if (frameCosine.isFinite()) {
                    cosines.add(frameCosine)
                    itemCosSum += frameCosine
                    itemCosMin =
                        if (itemFrames == 1) frameCosine else minOf(itemCosMin, frameCosine)
                }
            }

            if (itemFrames > 0) {
                sumAbs += itemSumAbs
                perItem.add(
                    VectorComparison(
                        itemId = item.id,
                        name = item.name,
                        frames = itemFrames,
                        identicalFrames = itemIdenticalFrames,
                        maxAbsDiff = itemMaxAbs,
                        meanAbsDiff = if (itemValues > 0) itemSumAbs / itemValues else 0.0,
                        cosineMean = if (itemFrames > 0) itemCosSum / itemFrames else Double.NaN,
                        cosineMin = itemCosMin
                    )
                )
            }
        }

        if (framesCompared == 0) return null

        return CompareSummary(
            items = perItem,
            dimension = dimension,
            frames = framesCompared,
            identicalFrames = identicalFrames,
            comparedValues = comparedValues,
            identicalValues = identicalValues,
            maxAbsDiff = maxAbs,
            meanAbsDiff = if (comparedValues > 0) sumAbs / comparedValues else 0.0,
            valuesAboveEpsilon = valuesAboveEpsilon,
            cosineMean = if (cosines.isEmpty()) Double.NaN else cosines.average(),
            cosineMin = if (cosines.isEmpty()) Double.NaN else cosines.min(),
            skippedFrames = skippedFrames
        )
    }

    private suspend fun prepareItem(item: BenchItem, maxFrames: Int): List<ByteArray> {
        val frames = mutableListOf<ByteArray>()
        if (item.isVideo) {
            videoKeyframeExtractor.forEachKeyframe(
                uriString = item.uri.toString(),
                maxEdgePx = FRAME_MAX_EDGE_PX
            ) { _, bitmap ->
                bitmapToJpeg(bitmap)?.let { frames.add(it) }
                frames.size < maxFrames
            }
        } else {
            val loaded = BitmapLoader.loadBitmapBlocking(
                contentResolver = context.contentResolver,
                uriString = item.uri.toString(),
                maxDimension = FRAME_MAX_EDGE_PX
            )
            if (loaded != null) {
                val bitmap = downscale(loaded, FRAME_MAX_EDGE_PX)
                val bytes = bitmapToJpeg(bitmap)
                bitmap.recycle()
                if (bytes != null) frames.add(bytes)
            }
        }
        return frames
    }

    private fun downscale(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val targetWidth = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetHeight = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = bitmap.scale(targetWidth, targetHeight)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    private fun bitmapToJpeg(bitmap: Bitmap): ByteArray? = runCatching {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
        stream.toByteArray()
    }.getOrNull()

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            } ?: uri.lastPathSegment ?: "Item"
        } catch (t: Throwable) {
            uri.lastPathSegment ?: "Item"
        }
    }

    private fun setProgress(label: String, fraction: Float) {
        _state.update {
            it.copy(progressLabel = label, progress = fraction.coerceIn(0f, 1f))
        }
    }

    fun buildReport(): String {
        val s = _state.value
        val builder = StringBuilder()
        builder.appendLine("CHRONICLE — EMBEDDING BENCHMARK")
        builder.appendLine(s.deviceLabel)
        builder.appendLine("Model: ${SemanticModelConfig.MODEL_FILE_NAME}")
        builder.appendLine(
            "Order: ${if (s.gpuFirst) "GPU → CPU" else "CPU → GPU"} · warm-up: ${if (s.warmUp) "on" else "off"} · frames per video: ${s.framesPerVideo}"
        )
        builder.appendLine("Items: ${s.items.size}")
        builder.appendLine(
            "Quiesced: auto index slice and cache warm-up cancelled · search index ${if (s.searchIndexStopped) "stopped" else "still running"} · ML lock held for both passes"
        )

        val winner = fasterLabel(s.cpu?.totalMs, s.gpu?.totalMs)
        if (winner != null) builder.appendLine("Winner: $winner")

        s.cpu?.let { appendSummary(builder, it) }
        s.gpu?.let { appendSummary(builder, it) }
        s.compare?.let { result ->
            result.cpuRepeat?.let { appendComparison(builder, "CPU run 1 vs CPU run 2", it) }
            result.gpuRepeat?.let { appendComparison(builder, "GPU run 1 vs GPU run 2", it) }
            result.cross?.let { appendComparison(builder, "CPU vs GPU", it) }
        }
        s.cpuError?.let { builder.appendLine("CPU error: $it") }
        s.gpuError?.let { builder.appendLine("GPU error: $it") }
        s.error?.let { builder.appendLine("Error: $it") }
        return builder.toString()
    }

    private fun appendSummary(builder: StringBuilder, summary: BackendSummary) {
        builder.appendLine()
        val threads = summary.threads?.let { " · $it threads" } ?: ""
        builder.appendLine("${summary.backend}$threads")
        builder.appendLine(
            "  init ${formatMs(summary.initMs)} · warm-up ${summary.warmUpMs?.let { formatMs(it) } ?: "skipped"}"
        )
        builder.appendLine(
            "  total ${formatMs(summary.totalMs)} over ${summary.frames} ${frameWord(summary.frames)} · ${
                formatMs(
                    summary.meanMs
                )
            } per frame"
        )
        summary.items.forEach { item ->
            val kind = if (item.isVideo) "video" else "photo"
            val cosine = item.cosineMean?.let {
                " · cosine mean ${formatCosine(it)} min ${formatCosine(item.cosineMin ?: it)}"
            } ?: ""
            builder.appendLine(
                "  ${item.name} ($kind, ${item.frames} ${frameWord(item.frames)}): total ${
                    formatMs(
                        item.totalMs
                    )
                } · mean ${formatMs(item.meanMs)} · min ${formatMs(item.minMs)} · max ${
                    formatMs(
                        item.maxMs
                    )
                }$cosine"
            )
        }
    }

    private fun appendComparison(
        builder: StringBuilder,
        label: String,
        comparison: CompareSummary
    ) {
        builder.appendLine()
        builder.appendLine("$label (${comparison.dimension} values per frame)")
        builder.appendLine(
            "  values compared ${comparison.comparedValues} · bit-identical ${comparison.identicalValues} · max |Δ| ${
                formatDiff(
                    comparison.maxAbsDiff
                )
            } · mean |Δ| ${formatDiff(comparison.meanAbsDiff)} · |Δ| > ${DIFF_EPSILON} : ${comparison.valuesAboveEpsilon}"
        )
        builder.appendLine(
            "  frames ${comparison.frames} · identical frames ${comparison.identicalFrames}/${comparison.frames} · cosine mean ${
                formatCosine(
                    comparison.cosineMean
                )
            } min ${formatCosine(comparison.cosineMin)}"
        )
        if (comparison.skippedFrames > 0) {
            builder.appendLine("  skipped frames ${comparison.skippedFrames}")
        }
        comparison.items.forEach { item ->
            builder.appendLine(
                "  ${item.name}: ${item.frames} ${frameWord(item.frames)} · identical ${item.identicalFrames}/${item.frames} · max |Δ| ${
                    formatDiff(
                        item.maxAbsDiff
                    )
                } · mean |Δ| ${formatDiff(item.meanAbsDiff)} · cosine min ${formatCosine(item.cosineMin)}"
            )
        }
    }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val x = a[i].toDouble()
            val y = b[i].toDouble()
            dot += x * y
            normA += x * x
            normB += y * y
        }
        val denominator = sqrt(normA) * sqrt(normB)
        return if (denominator == 0.0) Double.NaN else dot / denominator
    }
}

@Composable
fun EmbeddingBenchmarkScreen(
    viewModel: EmbeddingBenchmarkViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_BENCH_ITEMS)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addUris(uris)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header") { BenchHeader(state) }

        if (!state.modelReady) {
            item(key = "model") { MissingModelCard() }
        }

        item(key = "picker") {
            PickerCard(
                enabled = !state.isBusy && state.items.size < MAX_BENCH_ITEMS,
                itemCount = state.items.size,
                onPick = {
                    picker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onClear = viewModel::clearItems
            )
        }

        items(state.items, key = { "item_${it.id}" }) { item ->
            SelectedItemRow(
                item = item,
                framesPerVideo = state.framesPerVideo,
                enabled = !state.isBusy,
                onRemove = { viewModel.removeItem(item.id) }
            )
        }

        if (state.items.isNotEmpty()) {
            item(key = "options") {
                OptionsCard(
                    framesPerVideo = state.framesPerVideo,
                    warmUp = state.warmUp,
                    gpuFirst = state.gpuFirst,
                    hasVideo = state.items.any { it.isVideo },
                    enabled = !state.isBusy,
                    onFramesPerVideo = viewModel::setFramesPerVideo,
                    onWarmUp = viewModel::setWarmUp,
                    onGpuFirst = viewModel::setGpuFirst
                )
            }
        }

        item(key = "actions") {
            ActionsCard(
                state = state,
                onRun = viewModel::run,
                onCompare = viewModel::runCompare,
                onCancel = viewModel::cancel
            )
        }

        state.error?.let { message ->
            item(key = "error") { ErrorCard(message) }
        }
        state.cpuError?.let { message ->
            item(key = "cpu_error") { ErrorCard("CPU: $message") }
        }
        state.gpuError?.let { message ->
            item(key = "gpu_error") { ErrorCard("GPU: $message") }
        }

        if (state.cpu != null || state.gpu != null) {
            item(key = "summary") { SummaryCard(state) }

            state.compare?.let { result ->
                item(key = "compare") { CompareCard(result) }
            }

            item(key = "per_item_title") { SectionTitle("Per item") }
            val rows = comparisonRows(state.cpu, state.gpu)
            items(rows, key = { "row_${it.itemId}" }) { row -> ComparisonRow(row) }

            item(key = "copy") {
                OutlinedButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Embedding benchmark", viewModel.buildReport())
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text("Copy full report") }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun BenchHeader(state: BenchmarkState) {
    Column {
        Text(
            text = "Embedding benchmark",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "The same Super Boost profile, CPU backend against GPU backend, timed in milliseconds.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = state.deviceLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun MissingModelCard() {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "The Smart Search model is not downloaded. Open Settings → Indexing → Smart Search and download it first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun PickerCard(
    enabled: Boolean,
    itemCount: Int,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pick photos or videos",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Up to $MAX_BENCH_ITEMS items, $itemCount selected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPick,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) { Text("Choose items", fontWeight = FontWeight.Bold) }

                if (itemCount > 0) {
                    TextButton(
                        onClick = onClear,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Clear") }
                }
            }
        }
    }
}

@Composable
private fun SelectedItemRow(
    item: BenchItem,
    framesPerVideo: Int,
    enabled: Boolean,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.isVideo) "Video · up to $framesPerVideo keyframes" else "Photo · one frame",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OptionsCard(
    framesPerVideo: Int,
    warmUp: Boolean,
    gpuFirst: Boolean,
    hasVideo: Boolean,
    enabled: Boolean,
    onFramesPerVideo: (Int) -> Unit,
    onWarmUp: (Boolean) -> Unit,
    onGpuFirst: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (hasVideo) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Frames per video",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FRAMES_PER_VIDEO_OPTIONS.forEach { option ->
                            FilterChip(
                                selected = framesPerVideo == option,
                                onClick = { onFramesPerVideo(option) },
                                enabled = enabled,
                                label = { Text("$option") }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Warm-up frame",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Embeds one frame untimed before each pass so lazy graph setup is not counted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = warmUp, onCheckedChange = onWarmUp, enabled = enabled)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Run GPU first",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Flips the order so heat from the first pass does not always favour one backend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = gpuFirst, onCheckedChange = onGpuFirst, enabled = enabled)
            }
        }
    }
}

@Composable
private fun ActionsCard(
    state: BenchmarkState,
    onRun: () -> Unit,
    onCompare: () -> Unit,
    onCancel: () -> Unit
) {
    if (state.isBusy) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.progressLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(100)),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f)
                )
            }
        }
        return
    }

    val canRun = state.items.isNotEmpty() && state.modelReady
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onRun,
            enabled = canRun,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Icon(imageVector = Icons.Rounded.Bolt, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Run benchmark", fontWeight = FontWeight.Bold)
        }
        FilledTonalButton(
            onClick = onCompare,
            enabled = canRun,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Icon(imageVector = Icons.Rounded.CompareArrows, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Compare vectors exactly", fontWeight = FontWeight.Bold)
        }
        if (state.items.isEmpty()) {
            Text(
                text = "Pick at least one photo or video first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun SummaryCard(state: BenchmarkState) {
    val cpu = state.cpu
    val gpu = state.gpu
    val winner = fasterLabel(cpu?.totalMs, gpu?.totalMs)
    val slowest = maxOf(cpu?.totalMs ?: 0.0, gpu?.totalMs ?: 0.0)

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Result",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = winner ?: "Only one backend finished",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (cpu != null && slowest > 0.0) {
                TimingBar(
                    label = "CPU",
                    valueMs = cpu.totalMs,
                    maxMs = slowest,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (gpu != null && slowest > 0.0) {
                TimingBar(
                    label = "GPU",
                    valueMs = gpu.totalMs,
                    maxMs = slowest,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            cpu?.let { BackendLine(it) }
            if (cpu != null && gpu != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            gpu?.let { BackendLine(it) }

            val frames = cpu?.frames ?: gpu?.frames ?: 0
            val items = state.items.size
            if (frames > 0) {
                Text(
                    text = "$items ${if (items == 1) "item" else "items"} · $frames ${
                        frameWord(
                            frames
                        )
                    } · ${if (state.gpuFirst) "GPU → CPU" else "CPU → GPU"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TimingBar(label: String, valueMs: Double, maxMs: Double, color: Color) {
    val fraction = (valueMs / maxMs).toFloat().coerceIn(0.02f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(40.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(12.dp)
                .clip(RoundedCornerShape(100))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(100))
                    .background(color)
            )
        }
        Text(
            text = formatMs(valueMs),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(92.dp)
        )
    }
}

@Composable
private fun BackendLine(summary: BackendSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "${summary.backend}${summary.threads?.let { " · $it threads" } ?: ""}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "init ${formatMs(summary.initMs)} · warm-up ${summary.warmUpMs?.let { formatMs(it) } ?: "skipped"}",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "total ${formatMs(summary.totalMs)} · ${formatMs(summary.meanMs)} per frame · ${summary.frames} ${
                frameWord(
                    summary.frames
                )
            }",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompareCard(result: CompareResult) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vector comparison",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = overallVerdict(result),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = verdictColor(result)
                    )
                }
            }

            result.cpuRepeat?.let { CompareSection("CPU run 1 vs CPU run 2", it) }
            result.gpuRepeat?.let { CompareSection("GPU run 1 vs GPU run 2", it) }
            result.cross?.let { CompareSection("CPU vs GPU", it) }
        }
    }
}

private fun overallVerdict(result: CompareResult): String {
    val parts = mutableListOf<String>()
    result.cpuRepeat?.let { parts.add("CPU repeat ${if (it.allIdentical) "identical" else "differs"}") }
    result.gpuRepeat?.let { parts.add("GPU repeat ${if (it.allIdentical) "identical" else "differs"}") }
    result.cross?.let { parts.add("CPU vs GPU ${if (it.allIdentical) "identical" else "differs"}") }
    return parts.joinToString(" · ").ifEmpty { "No frames compared" }
}

@Composable
private fun verdictColor(result: CompareResult): Color {
    val summaries = listOfNotNull(result.cpuRepeat, result.gpuRepeat, result.cross)
    return if (summaries.isNotEmpty() && summaries.all { it.allIdentical }) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
private fun CompareSection(title: String, summary: CompareSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (summary.allIdentical) "identical" else "differs",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.allIdentical) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }
        StatRow("Values compared", formatLong(summary.comparedValues))
        StatRow("Bit-identical values", formatLong(summary.identicalValues))
        StatRow("Max |Δ|", formatDiff(summary.maxAbsDiff))
        StatRow("Mean |Δ|", formatDiff(summary.meanAbsDiff))
        StatRow("Values with |Δ| > ${DIFF_EPSILON}", formatLong(summary.valuesAboveEpsilon))
        StatRow("Frames identical", "${summary.identicalFrames}/${summary.frames}")
        StatRow(
            "Cosine mean / min",
            if (summary.cosineMean.isNaN()) "—"
            else "${formatCosine(summary.cosineMean)} / ${formatCosine(summary.cosineMin)}"
        )
        if (summary.skippedFrames > 0) {
            StatRow("Frames skipped", summary.skippedFrames.toString())
        }
        summary.items.forEach { item -> ItemCompareLine(item) }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ItemCompareLine(item: VectorComparison) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${item.frames} ${frameWord(item.frames)} · identical ${item.identicalFrames}/${item.frames} · max |Δ| ${
                formatDiff(
                    item.maxAbsDiff
                )
            } · cosine min ${formatCosine(item.cosineMin)}",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private data class ComparisonRowData(
    val itemId: String,
    val name: String,
    val isVideo: Boolean,
    val frames: Int,
    val cpuMs: Double?,
    val gpuMs: Double?,
    val cosineMean: Double?,
    val cosineMin: Double?
)

private fun comparisonRows(cpu: BackendSummary?, gpu: BackendSummary?): List<ComparisonRowData> {
    val ids = LinkedHashSet<String>()
    cpu?.items?.forEach { ids.add(it.itemId) }
    gpu?.items?.forEach { ids.add(it.itemId) }
    return ids.map { id ->
        val c = cpu?.items?.firstOrNull { it.itemId == id }
        val g = gpu?.items?.firstOrNull { it.itemId == id }
        ComparisonRowData(
            itemId = id,
            name = c?.name ?: g?.name ?: id,
            isVideo = c?.isVideo ?: g?.isVideo ?: false,
            frames = c?.frames ?: g?.frames ?: 0,
            cpuMs = c?.totalMs,
            gpuMs = g?.totalMs,
            cosineMean = g?.cosineMean,
            cosineMin = g?.cosineMin
        )
    }
}

@Composable
private fun ComparisonRow(row: ComparisonRowData) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${if (row.isVideo) "Video" else "Photo"} · ${row.frames} ${frameWord(row.frames)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "CPU ${row.cpuMs?.let { formatMs(it) } ?: "—"}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "GPU ${row.gpuMs?.let { formatMs(it) } ?: "—"}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            fasterLabel(row.cpuMs, row.gpuMs)?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            row.cosineMean?.let { mean ->
                Text(
                    text = "cosine ${formatCosine(mean)} · min ${formatCosine(row.cosineMin ?: mean)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun fasterLabel(cpuMs: Double?, gpuMs: Double?): String? {
    if (cpuMs == null || gpuMs == null || cpuMs <= 0.0 || gpuMs <= 0.0) return null
    val ratio = maxOf(cpuMs, gpuMs) / minOf(cpuMs, gpuMs)
    val winner = if (gpuMs < cpuMs) "GPU" else "CPU"
    return if (ratio < 1.02) "About the same" else "$winner ${
        String.format(
            Locale.US,
            "%.2f",
            ratio
        )
    }× faster"
}

private fun frameWord(count: Int): String = if (count == 1) "frame" else "frames"

private fun formatMs(value: Double): String = when {
    value >= 1000.0 -> String.format(Locale.US, "%.0f ms", value)
    value >= 10.0 -> String.format(Locale.US, "%.1f ms", value)
    else -> String.format(Locale.US, "%.2f ms", value)
}

private fun formatDiff(value: Double): String = String.format(Locale.US, "%.3e", value)

private fun formatCosine(value: Double): String = String.format(Locale.US, "%.6f", value)

private fun formatLong(value: Long): String = NumberFormat.getIntegerInstance().format(value)
