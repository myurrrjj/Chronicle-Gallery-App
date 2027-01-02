package com.myurrrjj.chronicle.trial

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.myurrrjj.chronicle.core.ml.SemanticEmbedder
import com.myurrrjj.chronicle.core.ml.SemanticModelConfig
import com.myurrrjj.chronicle.core.ml.SemanticVectorCodec
import com.myurrrjj.chronicle.core.search.SemanticMatchPolicy
import com.myurrrjj.chronicle.data.local.dao.SemanticDao
import com.myurrrjj.chronicle.domain.model.MediaAsset
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val PAGE_SIZE = 256
private const val MAX_CANDIDATES = 2000
private const val SWEEP_STEP = 0.005f
private const val MIN_SCORE_STEP = 0.005f
private const val RATIO_STEP = 0.01f
private const val GUARD_STEP = 0.01f
private const val TOP_K_MAX = 500
private const val THUMB_COUNT = 12
private const val CUT_COUNT = 6

enum class QueryExpectation { SHOULD_MATCH, VAGUE, NONSENSE }

data class TestQuery(
    val id: Long,
    val text: String,
    val expectation: QueryExpectation
)

data class QueryScore(
    val mediaId: Long,
    val score: Float
)

data class QueryResult(
    val query: TestQuery,
    val scores: List<QueryScore> = emptyList(),
    val centeredScores: List<QueryScore> = emptyList(),
    val scannedRows: Int = 0,
    val elapsedMs: Long = 0L,
    val error: String? = null
) {
    fun pick(centered: Boolean): List<QueryScore> = if (centered) centeredScores else scores
}


data class PolicyParams(
    val minScore: Float = SemanticMatchPolicy.MIN_SCORE,
    val relativeRatio: Float = SemanticMatchPolicy.RELATIVE_RATIO,
    val relativeGuardMinBest: Float = SemanticMatchPolicy.RELATIVE_GUARD_MIN_BEST,
    val topK: Int = SemanticMatchPolicy.TOP_K
)

data class PolicyOutcome(
    val cutoff: Float,
    val kept: List<QueryScore>,
    val cut: List<QueryScore>
)

data class CalibrationState(
    val modelReady: Boolean = false,
    val vectorRows: Int = 0,
    val media: Map<Long, MediaAsset> = emptyMap(),
    val queries: List<TestQuery> = defaultQueries(),
    val results: Map<Long, QueryResult> = emptyMap(),
    val params: PolicyParams = PolicyParams(),
    val useCentered: Boolean = false,
    val running: Boolean = false,
    val status: String = "",
    val error: String? = null
)

private fun defaultQueries(): List<TestQuery> = listOf(
    TestQuery(1L, "", QueryExpectation.SHOULD_MATCH),
    TestQuery(2L, "", QueryExpectation.SHOULD_MATCH),
    TestQuery(3L, "", QueryExpectation.VAGUE),
    TestQuery(4L, "", QueryExpectation.NONSENSE),
    TestQuery(5L, "", QueryExpectation.SHOULD_MATCH)
)

private fun evaluate(scores: List<QueryScore>, params: PolicyParams): PolicyOutcome {
    val best = scores.firstOrNull()?.score
        ?: return PolicyOutcome(Float.NaN, emptyList(), emptyList())
    val cutoff = cutoffFor(best, params)
    val kept = ArrayList<QueryScore>()
    val cut = ArrayList<QueryScore>()
    for (score in scores) {
        if (score.score >= cutoff) {
            if (kept.size < params.topK) kept.add(score) else cut.add(score)
        } else if (cut.size < CUT_COUNT) {
            cut.add(score)
        }
    }
    return PolicyOutcome(cutoff, kept, cut.take(CUT_COUNT))
}

private data class Summary(
    val minShouldMatchBest: Float?,
    val maxNonsenseBest: Float?,
    val gap: Float?,
    val suggestedMinScore: Float?,
    val failing: List<TestQuery>
)

private data class SweepWindow(
    val low: Float?,
    val high: Float?
)

private fun buildSummary(
    results: Map<Long, QueryResult>,
    outcomes: Map<Long, PolicyOutcome>,
    useCentered: Boolean
): Summary {
    val list = results.values.toList()
    val should = list.filter {
        it.query.expectation == QueryExpectation.SHOULD_MATCH && it.pick(useCentered).isNotEmpty()
    }
    val nonsense = list.filter {
        it.query.expectation == QueryExpectation.NONSENSE && it.pick(useCentered).isNotEmpty()
    }
    val minShould = should.minOfOrNull { it.pick(useCentered).first().score }
    val maxNonsense = nonsense.maxOfOrNull { it.pick(useCentered).first().score }
    val gap = if (minShould != null && maxNonsense != null) minShould - maxNonsense else null
    val suggested = if (gap != null && gap > 0f) {
        round3(maxNonsense!! + gap * 0.4f).coerceIn(0f, 1f)
    } else null
    val failing = list.filter { result ->
        val kept = outcomes[result.query.id]?.kept.orEmpty()
        when (result.query.expectation) {
            QueryExpectation.SHOULD_MATCH -> kept.isEmpty()
            QueryExpectation.NONSENSE -> kept.isNotEmpty()
            QueryExpectation.VAGUE -> false
        }
    }.map { it.query }
    return Summary(minShould, maxNonsense, gap, suggested, failing)
}

private fun cutoffFor(best: Float, params: PolicyParams): Float =
    if (best >= params.relativeGuardMinBest) maxOf(params.minScore, best * params.relativeRatio)
    else params.minScore

private fun sweepMinScore(
    results: Map<Long, QueryResult>,
    params: PolicyParams,
    useCentered: Boolean
): SweepWindow {
    val list = results.values.toList()
    val should = list.filter {
        it.query.expectation == QueryExpectation.SHOULD_MATCH && it.pick(useCentered).isNotEmpty()
    }
    val nonsense = list.filter {
        it.query.expectation == QueryExpectation.NONSENSE && it.pick(useCentered).isNotEmpty()
    }
    if (should.isEmpty()) return SweepWindow(null, null)
    var low: Float? = null
    var high: Float? = null
    val steps = (1f / SWEEP_STEP).roundToInt()
    for (index in 0..steps) {
        val minScore = index * SWEEP_STEP
        val candidate = params.copy(minScore = minScore)
        val shouldOk = should.all {
            val best = it.pick(useCentered).first().score
            cutoffFor(best, candidate) <= best
        }
        val nonsenseOk = nonsense.all {
            val best = it.pick(useCentered).first().score
            cutoffFor(best, candidate) > best
        }
        if (shouldOk && nonsenseOk) {
            if (low == null) low = minScore
            high = minScore
        }
    }
    return SweepWindow(low, high)
}

private fun round3(value: Float): Float = (value * 1000f).roundToInt() / 1000f

private fun fmt3(value: Float): String = String.format(Locale.US, "%.3f", value)

private fun fmt2(value: Float): String = String.format(Locale.US, "%.2f", value)

private fun expectationLabel(expectation: QueryExpectation): String = when (expectation) {
    QueryExpectation.SHOULD_MATCH -> "Should match"
    QueryExpectation.VAGUE -> "Vague"
    QueryExpectation.NONSENSE -> "Nonsense"
}

@HiltViewModel
class SemanticCalibrationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val semanticEmbedder: SemanticEmbedder,
    private val semanticDao: SemanticDao,
    private val mediaRepository: MediaRepository
) : ViewModel() {

    private val _state = MutableStateFlow(
        CalibrationState(modelReady = SemanticModelConfig.isModelDownloaded(context))
    )
    val state: StateFlow<CalibrationState> = _state.asStateFlow()

    private var job: Job? = null
    private var meanVector: FloatArray? = null

    init {
        refreshIndexInfo()
        loadMedia()
    }

    fun refreshIndexInfo() {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                runCatching {
                    semanticDao.getEmbeddingStamp(SemanticModelConfig.MODEL_VERSION).count
                }.getOrDefault(0)
            }
            _state.update { it.copy(vectorRows = rows) }
        }
    }

    private fun loadMedia() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { mediaRepository.getAllMedia().first() }.getOrDefault(emptyList())
            }
            _state.update { state -> state.copy(media = list.associateBy { it.id }) }
        }
    }

    fun updateQueryText(id: Long, text: String) {
        _state.update { state ->
            state.copy(
                queries = state.queries.map { if (it.id == id) it.copy(text = text) else it },
                results = state.results - id
            )
        }
    }

    fun updateExpectation(id: Long, expectation: QueryExpectation) {
        _state.update { state ->
            state.copy(
                queries = state.queries.map {
                    if (it.id == id) it.copy(expectation = expectation) else it
                },
                results = state.results - id
            )
        }
    }

    fun addQuery() {
        _state.update { state ->
            val nextId = (state.queries.maxOfOrNull { it.id } ?: 0L) + 1L
            state.copy(
                queries = state.queries + TestQuery(
                    nextId,
                    "",
                    QueryExpectation.SHOULD_MATCH
                )
            )
        }
    }

    fun removeQuery(id: Long) {
        _state.update { state ->
            state.copy(
                queries = state.queries.filterNot { it.id == id },
                results = state.results - id
            )
        }
    }

    fun setMinScore(value: Float) =
        _state.update { it.copy(params = it.params.copy(minScore = value.coerceIn(0f, 1f))) }

    fun setRelativeRatio(value: Float) =
        _state.update { it.copy(params = it.params.copy(relativeRatio = value.coerceIn(0f, 1f))) }

    fun setGuardMinBest(value: Float) =
        _state.update {
            it.copy(params = it.params.copy(relativeGuardMinBest = value.coerceIn(0f, 1f)))
        }

    fun setTopK(value: Int) =
        _state.update { it.copy(params = it.params.copy(topK = value.coerceIn(1, TOP_K_MAX))) }

    fun resetParams() = _state.update { it.copy(params = PolicyParams()) }

    fun setUseCentered(value: Boolean) = _state.update { it.copy(useCentered = value) }

    fun cancel() {
        job?.cancel()
    }

    fun runAll() {
        val current = _state.value
        if (current.running) return
        val targets = current.queries.filter { it.text.isNotBlank() }
        if (targets.isEmpty()) {
            _state.update { it.copy(error = "Type at least one query first.") }
            return
        }
        if (!current.modelReady) {
            _state.update { it.copy(error = "Smart Search model is not downloaded.") }
            return
        }
        job = viewModelScope.launch {
            _state.update {
                it.copy(running = true, error = null, status = "Starting…", results = emptyMap())
            }
            val collected = LinkedHashMap<Long, QueryResult>()
            try {
                for ((index, query) in targets.withIndex()) {
                    _state.update {
                        it.copy(status = "Scoring ${index + 1} of ${targets.size}: ${query.text}")
                    }
                    collected[query.id] = scoreOne(query)
                    _state.update { it.copy(results = collected.toMap()) }
                }
                _state.update {
                    it.copy(running = false, status = "Done — ${collected.size} queries scored")
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(running = false, status = "Cancelled") }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(running = false, error = e.message ?: "Run failed") }
            }
        }
    }

    private suspend fun scoreOne(query: TestQuery): QueryResult {
        val startedAt = SystemClock.elapsedRealtime()
        val vector = semanticEmbedder.embedText(query.text)
            ?: return QueryResult(query = query, error = "Text embedding failed")
        val mean = meanVector ?: withContext(Dispatchers.IO) { computeMean() }
        if (mean != null) meanVector = mean
        val centeredQuery = mean?.let { centerVector(vector, it) }
        val collected = withContext(Dispatchers.IO) {
            collectScores(vector, centeredQuery, mean)
        }
        return QueryResult(
            query = query,
            scores = collected.first,
            centeredScores = collected.second,
            scannedRows = collected.third,
            elapsedMs = SystemClock.elapsedRealtime() - startedAt
        )
    }

    private fun centerVector(vector: FloatArray, mean: FloatArray): FloatArray {
        val out = FloatArray(vector.size) { vector[it] - mean[it] }
        var sumSquares = 0.0
        for (value in out) sumSquares += value.toDouble() * value.toDouble()
        val norm = sqrt(sumSquares).toFloat()
        if (norm > 1e-12f) {
            for (index in out.indices) out[index] /= norm
        }
        return out
    }

    private suspend fun computeMean(): FloatArray? {
        val dimensions = SemanticModelConfig.EMBEDDING_DIM
        val sum = DoubleArray(dimensions)
        var count = 0
        var lastMediaId = Long.MIN_VALUE
        var lastTimestampMs = Long.MIN_VALUE

        while (true) {
            currentCoroutineContext().ensureActive()
            val page = semanticDao.getVectorPage(
                modelVersion = SemanticModelConfig.MODEL_VERSION,
                lastMediaId = lastMediaId,
                lastTimestampMs = lastTimestampMs,
                pageSize = PAGE_SIZE
            )
            if (page.isEmpty()) break

            for (row in page) {
                val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16) ?: continue
                for (index in 0 until dimensions) sum[index] += vector[index].toDouble()
                count++
            }

            val last = page.last()
            lastMediaId = last.mediaId
            lastTimestampMs = last.timestampMs
            if (page.size < PAGE_SIZE) break
        }

        if (count == 0) return null
        return FloatArray(dimensions) { (sum[it] / count).toFloat() }
    }

    private suspend fun collectScores(
        queryVector: FloatArray,
        centeredQuery: FloatArray?,
        mean: FloatArray?
    ): Triple<List<QueryScore>, List<QueryScore>, Int> {
        val best = HashMap<Long, Float>()
        val centeredBest = HashMap<Long, Float>()
        var scanned = 0
        var lastMediaId = Long.MIN_VALUE
        var lastTimestampMs = Long.MIN_VALUE

        while (true) {
            currentCoroutineContext().ensureActive()
            val page = semanticDao.getVectorPage(
                modelVersion = SemanticModelConfig.MODEL_VERSION,
                lastMediaId = lastMediaId,
                lastTimestampMs = lastTimestampMs,
                pageSize = PAGE_SIZE
            )
            if (page.isEmpty()) break

            for (row in page) {
                scanned++
                val vector = SemanticVectorCodec.decodeChecked(row.embeddingFp16) ?: continue
                val score = SemanticVectorCodec.dotProduct(queryVector, vector)
                if (score.isFinite()) {
                    val current = best[row.mediaId]
                    if (current == null || score > current) best[row.mediaId] = score
                }
                if (centeredQuery != null && mean != null) {
                    val centered = centerVector(vector, mean)
                    val centeredScore = SemanticVectorCodec.dotProduct(centeredQuery, centered)
                    if (centeredScore.isFinite()) {
                        val current = centeredBest[row.mediaId]
                        if (current == null || centeredScore > current) {
                            centeredBest[row.mediaId] = centeredScore
                        }
                    }
                }
            }

            val last = page.last()
            lastMediaId = last.mediaId
            lastTimestampMs = last.timestampMs
            if (page.size < PAGE_SIZE) break
        }

        return Triple(sortScores(best), sortScores(centeredBest), scanned)
    }

    private fun sortScores(best: Map<Long, Float>): List<QueryScore> = best.entries
        .sortedWith(compareByDescending<Map.Entry<Long, Float>> { it.value }.thenBy { it.key })
        .take(MAX_CANDIDATES)
        .map { QueryScore(it.key, it.value) }
}

@Composable
fun SemanticCalibrationScreen(
    viewModel: SemanticCalibrationViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val outcomes = remember(state.results, state.params, state.useCentered) {
        state.results.mapValues { (_, result) ->
            evaluate(result.pick(state.useCentered), state.params)
        }
    }
    val summary = remember(state.results, outcomes, state.useCentered) {
        buildSummary(state.results, outcomes, state.useCentered)
    }
    val sweep = remember(state.results, state.params, state.useCentered) {
        sweepMinScore(state.results, state.params, state.useCentered)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { HeaderCard(state, viewModel) }
        item { ParamsCard(state.params, viewModel) }
        items(state.queries, key = { it.id }) { query ->
            QueryCard(
                query = query,
                result = state.results[query.id],
                outcome = outcomes[query.id],
                media = state.media,
                useCentered = state.useCentered,
                onTextChange = { viewModel.updateQueryText(query.id, it) },
                onExpectation = { viewModel.updateExpectation(query.id, it) },
                onRemove = { viewModel.removeQuery(query.id) }
            )
        }
        item { SummaryCard(summary, sweep, onApply = { viewModel.setMinScore(it) }) }
        item { ReportCard(state, outcomes, sweep) }
    }
}

@Composable
private fun HeaderCard(state: CalibrationState, viewModel: SemanticCalibrationViewModel) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Semantic calibration",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoPill("Model ${if (state.modelReady) "ready" else "missing"}")
                InfoPill("Vectors ${state.vectorRows}")
                InfoPill("Media ${state.media.size}")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = state.useCentered,
                    onClick = { viewModel.setUseCentered(!state.useCentered) },
                    label = { Text("Centered scores") }
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.useCentered) "mean vector subtracted" else "plain cosine",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.running) {
                    Button(onClick = { viewModel.cancel() }) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                } else {
                    Button(onClick = { viewModel.runAll() }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Score all")
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { viewModel.addQuery() }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add query")
                }
                IconButton(onClick = { viewModel.refreshIndexInfo() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh rows")
                }
            }
            if (state.status.isNotBlank()) {
                Text(state.status, style = MaterialTheme.typography.bodySmall)
            }
            if (state.error != null) {
                Text(
                    state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ParamsCard(params: PolicyParams, viewModel: SemanticCalibrationViewModel) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Policy values",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            FloatParam(
                title = "MIN_SCORE",
                value = params.minScore,
                step = MIN_SCORE_STEP,
                sliderStep = MIN_SCORE_STEP,
                hint = "Absolute floor. 0 = keep everything, 1 = keep nothing.",
                onChange = { viewModel.setMinScore(it) }
            )
            FloatParam(
                title = "RELATIVE_RATIO",
                value = params.relativeRatio,
                step = RATIO_STEP,
                sliderStep = RATIO_STEP,
                hint = "Drops hits below best × ratio when the guard is active.",
                onChange = { viewModel.setRelativeRatio(it) }
            )
            FloatParam(
                title = "RELATIVE_GUARD_MIN_BEST",
                value = params.relativeGuardMinBest,
                step = GUARD_STEP,
                sliderStep = GUARD_STEP,
                hint = "The ratio guard only applies when the best hit reaches this.",
                onChange = { viewModel.setGuardMinBest(it) }
            )
            IntParam(
                title = "TOP_K",
                value = params.topK,
                hint = "Maximum kept hits per query (1–$TOP_K_MAX).",
                onChange = { viewModel.setTopK(it) }
            )
            TextButton(onClick = { viewModel.resetParams() }) {
                Text("Reset to production values")
            }
        }
    }
}

@Composable
private fun FloatParam(
    title: String,
    value: Float,
    step: Float,
    sliderStep: Float,
    hint: String,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onChange(round3(value - step)) }) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $title")
            }
            Text(
                text = fmt3(value),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(64.dp)
            )
            IconButton(onClick = { onChange(round3(value + step)) }) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $title")
            }
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            valueRange = 0f..1f,
            steps = (1f / sliderStep).roundToInt() - 1
        )
        Text(hint, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun IntParam(
    title: String,
    value: Int,
    hint: String,
    onChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onChange(value - 1) }) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease $title")
            }
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(64.dp)
            )
            IconButton(onClick = { onChange(value + 1) }) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase $title")
            }
        }
        Slider(
            value = value.toFloat().coerceIn(1f, TOP_K_MAX.toFloat()),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 1f..TOP_K_MAX.toFloat(),
            steps = TOP_K_MAX - 2
        )
        Text(hint, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun QueryCard(
    query: TestQuery,
    result: QueryResult?,
    outcome: PolicyOutcome?,
    media: Map<Long, MediaAsset>,
    useCentered: Boolean,
    onTextChange: (String) -> Unit,
    onExpectation: (QueryExpectation) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QueryExpectation.entries.forEach { expectation ->
                    FilterChip(
                        selected = query.expectation == expectation,
                        onClick = { onExpectation(expectation) },
                        label = { Text(expectationLabel(expectation)) },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove query")
                }
            }
            OutlinedTextField(
                value = query.text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("e.g. a red motorcycle parked outside") }
            )
            if (result != null) {
                if (result.error != null) {
                    Text(
                        result.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    val active = result.pick(useCentered)
                    val best = active.firstOrNull()?.score ?: 0f
                    val second = active.getOrNull(1)?.score
                    val rawBest = result.scores.firstOrNull()?.score
                    val centeredBest = result.centeredScores.firstOrNull()?.score
                    Text(
                        text = "rawBest=${rawBest?.let { fmt3(it) } ?: "-"} · " +
                                "centeredBest=${centeredBest?.let { fmt3(it) } ?: "-"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (useCentered) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Text(
                        text = "activeBest=${fmt3(best)}" +
                                (second?.let { " · next=${fmt3(it)}" } ?: "") +
                                " · candidates=${active.size} · scanned=${result.scannedRows}" +
                                " · ${result.elapsedMs} ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            if (outcome != null && outcome.cutoff.isFinite()) {
                val verdict = when (query.expectation) {
                    QueryExpectation.SHOULD_MATCH ->
                        if (outcome.kept.isNotEmpty()) "pass" else "fail — nothing kept"

                    QueryExpectation.NONSENSE ->
                        if (outcome.kept.isEmpty()) "pass" else "fail — ${outcome.kept.size} noise"

                    QueryExpectation.VAGUE -> "${outcome.kept.size} kept"
                }
                Text(
                    text = "cutoff=${fmt3(outcome.cutoff)} · kept=${outcome.kept.size} · $verdict",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (verdict.startsWith("fail")) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                if (outcome.kept.isNotEmpty()) {
                    ThumbRow(
                        title = "Kept · top ${minOf(outcome.kept.size, THUMB_COUNT)}",
                        scores = outcome.kept.take(THUMB_COUNT),
                        media = media,
                        dimmed = false
                    )
                }
                if (outcome.cut.isNotEmpty()) {
                    ThumbRow(
                        title = "Cut",
                        scores = outcome.cut,
                        media = media,
                        dimmed = true
                    )
                }
            }
        }
    }
}

@Composable
private fun ThumbRow(
    title: String,
    scores: List<QueryScore>,
    media: Map<Long, MediaAsset>,
    dimmed: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(scores, key = { it.mediaId }) { score ->
                val asset = media[score.mediaId]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(84.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    ) {
                        if (asset != null) {
                            AsyncImage(
                                model = asset.uriString,
                                contentDescription = asset.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(if (dimmed) 0.4f else 1f)
                            )
                        }
                        if (asset?.isVideo == true) {
                            Text(
                                text = "▶",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                            )
                        }
                    }
                    Text(
                        text = fmt3(score.score),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (asset != null) {
                        Text(
                            text = asset.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    summary: Summary,
    sweep: SweepWindow,
    onApply: (Float) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Summary",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            SummaryLine(
                "Lowest should-match rawBest",
                summary.minShouldMatchBest?.let { fmt3(it) } ?: "—"
            )
            SummaryLine(
                "Highest nonsense rawBest",
                summary.maxNonsenseBest?.let { fmt3(it) } ?: "—"
            )
            SummaryLine("Gap", summary.gap?.let { fmt3(it) } ?: "—")
            SummaryLine(
                "Suggested MIN_SCORE",
                summary.suggestedMinScore?.let { fmt3(it) } ?: "—"
            )
            SummaryLine(
                "MIN_SCORE window that passes",
                if (sweep.low != null && sweep.high != null) {
                    "${fmt3(sweep.low)} – ${fmt3(sweep.high)}"
                } else {
                    "no passing value"
                }
            )
            if (summary.suggestedMinScore != null) {
                TextButton(onClick = { onApply(summary.suggestedMinScore) }) {
                    Text("Apply suggested MIN_SCORE")
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            if (summary.failing.isEmpty()) {
                Text(
                    "Every query passes with these values.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    "Failing: " + summary.failing.joinToString(" · ") { "\"${it.text}\"" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun SummaryLine(title: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ReportCard(
    state: CalibrationState,
    outcomes: Map<Long, PolicyOutcome>,
    sweep: SweepWindow
) {
    val context = LocalContext.current
    val report = remember(state, outcomes, sweep) { buildReport(state, outcomes, sweep) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Report",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { copyToClipboard(context, report) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
            }
            Text(report, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun buildReport(
    state: CalibrationState,
    outcomes: Map<Long, PolicyOutcome>,
    sweep: SweepWindow
): String {
    val builder = StringBuilder()
    builder.appendLine("Semantic score calibration")
    builder.appendLine("vectors=${state.vectorRows} rows")
    builder.appendLine(
        "MIN_SCORE=${fmt3(state.params.minScore)} RELATIVE_RATIO=${fmt2(state.params.relativeRatio)} " +
                "RELATIVE_GUARD_MIN_BEST=${fmt2(state.params.relativeGuardMinBest)} TOP_K=${state.params.topK} " +
                "mode=${if (state.useCentered) "centered" else "raw"}"
    )
    state.queries.forEach { query ->
        val result = state.results[query.id] ?: return@forEach
        val outcome = outcomes[query.id]
        val rawBest = result.scores.firstOrNull()?.score
        val centeredBest = result.centeredScores.firstOrNull()?.score
        builder.appendLine(
            "${expectationLabel(query.expectation).uppercase(Locale.US)} \"${query.text}\" " +
                    "rawBest=${rawBest?.let { fmt3(it) } ?: "-"} " +
                    "centeredBest=${centeredBest?.let { fmt3(it) } ?: "-"} " +
                    "cutoff=${
                        outcome?.cutoff?.takeIf { it.isFinite() }?.let { fmt3(it) } ?: "-"
                    } " +
                    "kept=${outcome?.kept?.size ?: 0} " +
                    "top=${outcome?.kept?.firstOrNull()?.score?.let { fmt3(it) } ?: "-"}"
        )
    }
    builder.appendLine(
        "minScore window=" + (sweep.low?.let { fmt3(it) } ?: "-") + ".." +
                (sweep.high?.let { fmt3(it) } ?: "-")
    )
    return builder.toString()
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("semantic-calibration", text))
}
