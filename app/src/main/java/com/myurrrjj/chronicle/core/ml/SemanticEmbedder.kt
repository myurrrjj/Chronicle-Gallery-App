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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private var engineUseGpu: Boolean? = null
    private val normalizedOptions = EmbeddingOptions(normalize = true)

    fun isModelReady(): Boolean = SemanticModelConfig.isModelDownloaded(context)

    suspend fun embedText(query: String): FloatArray? {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return null
        val profile = mlCpuController.currentProfile()
        return engineMutex.withLock {
            mlCpuController.runOnMlThread {
                val activeEngine = ensureInitializedLocked(profile.maxThreads, profile.useGpu)
                    ?: return@runOnMlThread null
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
    }

    suspend fun embedBitmap(bitmap: Bitmap): FloatArray? {
        val jpegBytes = mlCpuController.runOnMlThread { bitmapToJpegBytes(bitmap) } ?: return null
        return embedImageBytes(jpegBytes)
    }


    suspend fun embedImageBytes(imageBytes: ByteArray): FloatArray? {
        if (imageBytes.isEmpty()) return null

        val profile = mlCpuController.currentProfile()

        return engineMutex.withLock {
            mlCpuController.runOnMlThread {
                val activeEngine = ensureInitializedLocked(profile.maxThreads, profile.useGpu)
                    ?: return@runOnMlThread null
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
    }

    suspend fun close() {
        engineMutex.withLock {
            mlCpuController.runOnMlThread {
                val current = engine
                engine = null
                engineThreads = null
                engineUseGpu = null
                if (current != null) {
                    runCatching { current.close() }
                }
            }
        }
    }

    private fun ensureInitializedLocked(threads: Int, useGpu: Boolean): EmbeddingEngine? {
        val current = engine
        if (current != null && engineThreads == threads && engineUseGpu == useGpu) return current

        if (!SemanticModelConfig.isModelDownloaded(context)) {
            return null
        }

        if (current != null) {
            engine = null
            engineThreads = null
            engineUseGpu = null
            runCatching { current.close() }
        }

        val modelPath = SemanticModelConfig.modelFile(context).absolutePath
        val cacheDir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }.absolutePath

        val created = tryCreateEngine(modelPath, cacheDir, threads, useGpu) ?: return null
        engine = created
        engineThreads = threads
        engineUseGpu = useGpu
        return created
    }

    private fun tryCreateEngine(
        modelPath: String, cacheDir: String, threads: Int, useGpu: Boolean
    ): EmbeddingEngine? {
//        if (useGpu) {
//            createEngine(modelPath, cacheDir, Backend.GPU(), Backend.GPU())?.let { return it }
//            Log.w(TAG, "GPU backend unavailable, falling back to CPU")
//        }
        return createEngine(
            modelPath = modelPath,
            cacheDir = cacheDir,
            backend = Backend.CPU(threadCount = threads),
            visionBackend = Backend.CPU()
        )

    }

    private fun createEngine(
        modelPath: String, cacheDir: String, backend: Backend, visionBackend: Backend
    ): EmbeddingEngine? {
        var candidate: EmbeddingEngine? = null
        return try {
            val config = EmbeddingEngineConfig(
                modelPath = modelPath,
                backend = backend,
                visionBackend = visionBackend,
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
