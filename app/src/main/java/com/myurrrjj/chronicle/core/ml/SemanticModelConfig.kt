package com.myurrrjj.chronicle.core.ml

import android.content.Context
import java.io.File

object SemanticModelConfig {
    const val MODEL_VERSION = 1
    const val EMBEDDING_DIM = 768
    const val APPROX_MODEL_SIZE_MB = 388
    const val MIN_FREE_STORAGE_BYTES = 600L * 1024L * 1024L
    const val MODEL_SIZE_BYTES = 387_710_976L
    const val MODEL_SHA256 = "92dcbea108899e5d6e30d919b0744f90d9967e80c67a4ab5503ac16d54f62eb0"

    const val MODEL_DIR_NAME = "models"
    const val MODEL_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm"
    const val TEMP_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm.part"
    const val VERIFIED_MARKER_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm.verified"

    const val MODEL_DOWNLOAD_URL =
        "https://huggingface.co/litert-community/embeddinggemma-2-text-vision-440m-litert-lm/resolve/main/embeddinggemma-2-text-vision-440m.litertlm"

    const val QUERY_TASK_PREFIX = "task: search result | query: "

    fun modelDirectory(context: Context): File = File(context.filesDir, MODEL_DIR_NAME)

    fun modelFile(context: Context): File = File(modelDirectory(context), MODEL_FILE_NAME)

    fun tempDownloadFile(context: Context): File = File(modelDirectory(context), TEMP_FILE_NAME)

    fun verifiedMarkerFile(context: Context): File =
        File(modelDirectory(context), VERIFIED_MARKER_FILE_NAME)

    fun writeVerifiedMarker(context: Context) {
        val file = modelFile(context)
        verifiedMarkerFile(context).writeText(
            "$MODEL_VERSION:${file.length()}:${file.lastModified()}"
        )
    }

    fun isModelDownloaded(context: Context): Boolean {
        val file = modelFile(context)
        if (!file.exists() || file.length() != MODEL_SIZE_BYTES) return false
        val marker = verifiedMarkerFile(context)
        if (!marker.exists()) return false
        val parts = marker.readText().trim().split(":")
        return parts.size == 3 && parts[0].toIntOrNull() == MODEL_VERSION && parts[1].toLongOrNull() == file.length() && parts[2].toLongOrNull() == file.lastModified()
    }
}
