package com.myurrrjj.chronicle.core.ml

import android.content.Context
import java.io.File

object SemanticModelConfig {
    const val MODEL_VERSION = 1
    const val EMBEDDING_DIM = 768
    const val APPROX_MODEL_SIZE_MB = 388
    const val MIN_FREE_STORAGE_BYTES = 600L * 1024L * 1024L

    const val MODEL_DIR_NAME = "models"
    const val MODEL_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm"
    const val TEMP_FILE_NAME = "embeddinggemma-2-text-vision-440m.litertlm.part"

    const val MODEL_DOWNLOAD_URL =
        "https://huggingface.co/litert-community/embeddinggemma-2-text-vision-440m-litert-lm/resolve/main/embeddinggemma-2-text-vision-440m.litertlm"

    const val QUERY_TASK_PREFIX = "task: search result | query: "

    fun modelDirectory(context: Context): File = File(context.filesDir, MODEL_DIR_NAME)

    fun modelFile(context: Context): File = File(modelDirectory(context), MODEL_FILE_NAME)

    fun tempDownloadFile(context: Context): File = File(modelDirectory(context), TEMP_FILE_NAME)

    fun isModelDownloaded(context: Context): Boolean {
        val file = modelFile(context)
        return file.exists() && file.length() > 100L * 1024L * 1024L
    }
}