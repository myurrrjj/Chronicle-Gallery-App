package com.myurrrjj.chronicle.core.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SemanticEmbedder @Inject constructor(
    @ApplicationContext private val context: Context, private val mlCpuController: MlCpuController
) {

    private val engineMutex = Mutex()
    private var engine: EmbeddingEngine? = null
    private var engineThreads: Int? = null
    private val normalizedOptions = EmbeddingOptions(normalize = true)

    fun isModelReady(): Boolean = SemanticModelConfig.isModelDownloaded(context)

    suspend fun embedText(query: String): FloatArray? = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return@withContext null

        val threads = mlCpuController.currentProfile().maxThreads

        engineMutex.withLock {
            val activeEngine = ensureInitializedLocked(threads) ?: return@withLock null
            val prompt = SemanticModelConfig.QUERY_TASK_PREFIX + cleaned
            try {
                val raw = activeEngine.computeEmbedding(
                    listOf(InputData.Text(prompt)), normalizedOptions
                ).embedding
                raw.takeIf { SemanticVectorCodec.isValid(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Text embedding failed", e)
                null
            } catch (e: LinkageError) {
                Log.e(TAG, "Text embedding native library unavailable", e)
                null
            }
        }
    }

    suspend fun embedBitmap(bitmap: Bitmap): FloatArray? = withContext(Dispatchers.IO) {
        val jpegBytes = bitmapToJpegBytes(bitmap) ?: return@withContext null
        embedImageBytes(jpegBytes)
    }

    suspend fun embedImageBytes(imageBytes: ByteArray): FloatArray? = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) return@withContext null

        val threads = mlCpuController.currentProfile().maxThreads

        engineMutex.withLock {
            val activeEngine = ensureInitializedLocked(threads) ?: return@withLock null
            try {
                val raw = activeEngine.computeEmbedding(
                    listOf(InputData.Image(imageBytes)), normalizedOptions
                ).embedding
                raw.takeIf { SemanticVectorCodec.isValid(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image embedding failed", e)
                null
            } catch (e: LinkageError) {
                Log.e(TAG, "Image embedding native library unavailable", e)
                null
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            val current = engine
            engine = null
            engineThreads = null
            if (current != null) {
                runCatching { current.close() }
            }
        }
    }

    private fun ensureInitializedLocked(threads: Int): EmbeddingEngine? {
        val current = engine
        if (current != null && engineThreads == threads) return current

        if (!SemanticModelConfig.isModelDownloaded(context)) {
            return null
        }

        if (current != null) {
            engine = null
            engineThreads = null
            runCatching { current.close() }
        }

        val modelPath = SemanticModelConfig.modelFile(context).absolutePath
        val cacheDir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }.absolutePath

        val created = tryCreateEngine(
            modelPath = modelPath, cacheDir = cacheDir, threads = threads
        ) ?: return null

        engine = created
        engineThreads = threads
        return created
    }

    private fun tryCreateEngine(
        modelPath: String, cacheDir: String, threads: Int
    ): EmbeddingEngine? {
        var candidate: EmbeddingEngine? = null
        return try {
            val config = EmbeddingEngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(threadCount = threads),
                visionBackend = Backend.CPU(),
                cacheDir = cacheDir
            )
            val created = EmbeddingEngine(config)
            candidate = created
            created.initialize()
            created
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize EmbeddingEngine", e)
            runCatching { candidate?.close() }
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "EmbeddingEngine native library unavailable", e)
            runCatching { candidate?.close() }
            null
        }
    }

    private fun bitmapToJpegBytes(bitmap: Bitmap): ByteArray? {
        return try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            stream.toByteArray()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encode bitmap to JPEG", e)
            null
        }
    }

    private companion object {
        const val TAG = "SemanticEmbedder"
        const val CACHE_DIR_NAME = "litertlm_cache"
        const val JPEG_QUALITY = 85
    }
}
