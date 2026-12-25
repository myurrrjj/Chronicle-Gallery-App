package com.myurrrjj.chronicle.core.work.runner

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import com.myurrrjj.chronicle.core.util.hasFullMediaAccess
import com.myurrrjj.chronicle.core.util.readMediaStoreStamp
import com.myurrrjj.chronicle.core.work.BackgroundTaskRegistry
import com.myurrrjj.chronicle.data.local.dao.FaceDao
import com.myurrrjj.chronicle.domain.repository.MediaRepository
import com.myurrrjj.chronicle.domain.repository.SEARCH_INDEX_FORMAT_VERSION
import com.myurrrjj.chronicle.domain.repository.SearchRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import java.security.MessageDigest
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class RunnerOutcome {
    SUCCESS, RETRY, FAILURE
}

@Singleton
class SearchSyncRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository,
    private val searchRepository: SearchRepository,
    private val faceDao: FaceDao,
    private val registry: BackgroundTaskRegistry
) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun run(forceScan: Boolean, runAttemptCount: Int): RunnerOutcome {
        try {
            if (!hasFullMediaAccess(context)) {
                registry.updateSearchStatus(isRunning = false, error = null)
                return RunnerOutcome.SUCCESS
            }

            val favouriteIds = mediaRepository.getFavorites().first().map { it.id }.toSet()
            val checkpoint = createCheckpoint(favouriteIds)
            val savedCheckpoint = preferences.getString(KEY_CHECKPOINT, null)

            if (!forceScan && checkpoint != null && checkpoint == savedCheckpoint) {
                registry.updateSearchStatus(isRunning = false, error = null)
                return RunnerOutcome.SUCCESS
            }

            registry.updateSearchStatus(isRunning = true, error = null)
            preferences.edit(commit = true) { remove(KEY_CHECKPOINT) }

            val media = mediaRepository.getAllMedia(forceRefresh = forceScan).first()
            searchRepository.syncSearchIndex(media, favouriteIds).collect { }

            if (checkpoint != null && checkpoint == createCheckpoint(favouriteIds)) {
                preferences.edit(commit = true) { putString(KEY_CHECKPOINT, checkpoint) }
            }

            registry.updateSearchStatus(isRunning = false, error = null)
            return RunnerOutcome.SUCCESS

        } catch (e: CancellationException) {
            registry.updateSearchStatus(isRunning = false, error = null)
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Media permission unavailable", e)
            registry.updateSearchStatus(isRunning = false, error = null)
            return RunnerOutcome.SUCCESS
        } catch (e: Exception) {
            Log.e(TAG, "Search indexing failed", e)
            if (runAttemptCount < 2) {
                registry.updateSearchStatus(isRunning = false, error = null)
                return RunnerOutcome.RETRY
            }
            registry.updateSearchStatus(
                isRunning = false, error = "Couldn't update the search index."
            )
            return RunnerOutcome.FAILURE
        }
    }

    private suspend fun createCheckpoint(favouriteIds: Set<Long>): String? {
        val volumes = readMediaStoreStamp(context) ?: return null
        val namedClusters = faceDao.getNamedClusterStamps()
        val faceCount = faceDao.getFaceCount()

        val data = JSONArray().apply {
            put(SEARCH_INDEX_FORMAT_VERSION)
            put(ZoneId.systemDefault().id)
            put(Locale.getDefault(Locale.Category.FORMAT).toLanguageTag())
            volumes.forEach { volume ->
                put(JSONArray().put(volume.volume).put(volume.version).put(volume.generation))
            }
            put(JSONArray(favouriteIds.sorted()))
            put(faceCount)
            namedClusters.forEach { cluster ->
                put(
                    JSONArray().put(cluster.clusterId).put(cluster.personLabel)
                        .put(cluster.lastUpdatedAt)
                )
            }
        }

        val hash =
            MessageDigest.getInstance("SHA-256").digest(data.toString().toByteArray(Charsets.UTF_8))

        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    companion object {
        private const val TAG = "SearchSyncRunner"
        private const val PREFS_NAME = "search_index_checkpoint"
        private const val KEY_CHECKPOINT = "checkpoint"
    }
}