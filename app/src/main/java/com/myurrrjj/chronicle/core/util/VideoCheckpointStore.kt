package com.myurrrjj.chronicle.core.util

import android.content.Context
import com.myurrrjj.chronicle.domain.model.MediaAsset

internal class VideoCheckpointStore(context: Context) {

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(
            "video_checkpoints", Context.MODE_PRIVATE
        )
    }

    private companion object {
        const val EXPIRY_MS = 30L * 24 * 60 * 60 * 1000
        const val MIN_POSITION_MS = 5_000L
    }

    private fun key(media: MediaAsset): String =
        media.thumbnailCacheKey ?: "${media.uriString}:${media.size}:${media.dateAdded}"

    fun restore(media: MediaAsset): Long {
        val now = System.currentTimeMillis()
        val targetKey = key(media)
        val editor = prefs.edit()
        var position = 0L
        for ((key, value) in prefs.all) {
            val entry = value as? String
            val savedPosition = entry?.substringBefore(':')?.toLongOrNull()
            val savedAt = entry?.substringAfter(':')?.toLongOrNull()

            if (savedPosition == null || savedAt == null || now - savedAt >= EXPIRY_MS) {
                editor.remove(key)
            } else if (key == targetKey) {
                position = savedPosition
            }
        }

        editor.apply()
        return position
    }

    fun save(
        media: MediaAsset, positionMs: Long, durationMs: Long
    ) {
        if (durationMs <= 0L) return
        if (positionMs < MIN_POSITION_MS || durationMs - positionMs <= MIN_POSITION_MS) {
            clear(media)
            return
        }
        val key = key(media)
        val previousPosition = prefs.getString(key, null)?.substringBefore(':')?.toLongOrNull()
        if (previousPosition == positionMs) return
        prefs.edit().putString(
            key, "$positionMs:${System.currentTimeMillis()}"
        ).apply()
    }

    fun clear(media: MediaAsset) {
        prefs.edit().remove(key(media)).apply()
    }
}