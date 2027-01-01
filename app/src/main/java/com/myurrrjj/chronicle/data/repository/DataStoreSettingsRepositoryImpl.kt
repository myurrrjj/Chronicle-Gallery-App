package com.myurrrjj.chronicle.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.myurrrjj.chronicle.domain.model.AppSettings
import com.myurrrjj.chronicle.domain.model.FaceIndexingOptions
import com.myurrrjj.chronicle.domain.model.FaceIndexingSchedule
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

class DataStoreSettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {
    private object PreferencesKey {
        val AUTO_PLAY_VIDEOS = booleanPreferencesKey("auto_play_videos")
        val VIDEO_SEEK_SECONDS = intPreferencesKey("video_seek_seconds")
        val DEFAULT_VIEW_MODE = stringPreferencesKey("default_view_mode")

        val FACE_INDEXING_PAUSED = booleanPreferencesKey("face_indexing_paused")
        val FACE_INDEXING_SCHEDULE = stringPreferencesKey("face_indexing_schedule")
        val FACE_INDEXING_PAUSE_LOW_BATTERY =
            booleanPreferencesKey("face_indexing_pause_low_battery")
        val FACE_INDEXING_PAUSE_LOW_STORAGE =
            booleanPreferencesKey("face_indexing_pause_low_storage")
        val SEMANTIC_SEARCH_ENABLED = booleanPreferencesKey("semantic_search_enabled")
        val SEMANTIC_INDEXING_PAUSED = booleanPreferencesKey("semantic_indexing_paused")
        val SEMANTIC_DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("semantic_download_wifi_only")
        val SEMANTIC_INDEXING_SCHEDULE = stringPreferencesKey("semantic_indexing_schedule")
        val BOOST_CPU_WHILE_CHARGING = booleanPreferencesKey("boost_cpu_while_charging")
        val SEMANTIC_START_PENDING = booleanPreferencesKey("semantic_start_pending")
        val SEMANTIC_GENERATION = longPreferencesKey("semantic_generation")
        val FACE_VIDEO_KEYFRAME_VERSION = intPreferencesKey("face_video_keyframe_version")
        val SEMANTIC_VIDEO_KEYFRAME_VERSION = intPreferencesKey("semantic_video_keyframe_version")
        val SEMANTIC_AUTO_RUN_LOG = stringPreferencesKey("semantic_auto_run_log")
    }

    override val settings: Flow<AppSettings> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }.map { preferences ->
        val autoPlay = preferences[PreferencesKey.AUTO_PLAY_VIDEOS] ?: true
        val viewModeString =
            preferences[PreferencesKey.DEFAULT_VIEW_MODE] ?: GalleryViewMode.DAY.name
        val viewMode = try {
            GalleryViewMode.valueOf(viewModeString)
        } catch (e: Exception) {
            GalleryViewMode.DAY
        }


        val scheduleString = preferences[PreferencesKey.FACE_INDEXING_SCHEDULE]
            ?: FaceIndexingSchedule.MANUAL_ONLY.name
        val schedule = try {
            FaceIndexingSchedule.valueOf(scheduleString)
        } catch (e: Exception) {
            FaceIndexingSchedule.MANUAL_ONLY
        }

        val semanticScheduleString = preferences[PreferencesKey.SEMANTIC_INDEXING_SCHEDULE]
            ?: FaceIndexingSchedule.WHILE_CHARGING.name
        val semanticSchedule = try {
            FaceIndexingSchedule.valueOf(semanticScheduleString)
        } catch (e: Exception) {
            FaceIndexingSchedule.WHILE_CHARGING
        }

        AppSettings(
            autoPlayVideo = autoPlay,
            videoSeekSeconds = preferences[PreferencesKey.VIDEO_SEEK_SECONDS] ?: 5,

            defaultGalleryViewMode = viewMode,
            faceIndexingPaused = preferences[PreferencesKey.FACE_INDEXING_PAUSED] ?: false,
            faceIndexingOptions = FaceIndexingOptions(
                schedule = schedule,
                pauseOnLowBattery = preferences[PreferencesKey.FACE_INDEXING_PAUSE_LOW_BATTERY]
                    ?: true,
                pauseOnLowStorage = preferences[PreferencesKey.FACE_INDEXING_PAUSE_LOW_STORAGE]
                    ?: true
            ),
            semanticSearchEnabled = preferences[PreferencesKey.SEMANTIC_SEARCH_ENABLED] ?: false,
            semanticIndexingPaused = preferences[PreferencesKey.SEMANTIC_INDEXING_PAUSED] ?: false,
            semanticDownloadWifiOnly = preferences[PreferencesKey.SEMANTIC_DOWNLOAD_WIFI_ONLY]
                ?: true,
            semanticIndexingSchedule = semanticSchedule,
            boostCpuWhileCharging = preferences[PreferencesKey.BOOST_CPU_WHILE_CHARGING] ?: false,
            semanticStartPending = preferences[PreferencesKey.SEMANTIC_START_PENDING] ?: false,
            semanticGeneration = preferences[PreferencesKey.SEMANTIC_GENERATION] ?: 0L,
            faceVideoKeyframeVersion = preferences[PreferencesKey.FACE_VIDEO_KEYFRAME_VERSION] ?: 1,
            semanticVideoKeyframeVersion = preferences[PreferencesKey.SEMANTIC_VIDEO_KEYFRAME_VERSION]
                ?: 1,
            semanticAutoRunLog = preferences[PreferencesKey.SEMANTIC_AUTO_RUN_LOG] ?: ""


        )
    }


    override suspend fun updateAutoPlayVideos(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.AUTO_PLAY_VIDEOS] = enabled
        }
    }

    override suspend fun updateVideoSeekSeconds(seconds: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.VIDEO_SEEK_SECONDS] = seconds
        }
    }


    override suspend fun updateDefaultGalleryViewMode(viewMode: GalleryViewMode) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.DEFAULT_VIEW_MODE] = viewMode.name
        }
    }

    override suspend fun setFaceIndexingPaused(paused: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.FACE_INDEXING_PAUSED] = paused
        }
    }

    override suspend fun updateFaceIndexingOptions(options: FaceIndexingOptions) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.FACE_INDEXING_SCHEDULE] = options.schedule.name
            preferences[PreferencesKey.FACE_INDEXING_PAUSE_LOW_BATTERY] = options.pauseOnLowBattery
            preferences[PreferencesKey.FACE_INDEXING_PAUSE_LOW_STORAGE] = options.pauseOnLowStorage
        }
    }

    override suspend fun setSemanticSearchEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_SEARCH_ENABLED] = enabled
        }
    }

    override suspend fun setSemanticIndexingPaused(paused: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_INDEXING_PAUSED] = paused
        }
    }

    override suspend fun setSemanticDownloadWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_DOWNLOAD_WIFI_ONLY] = wifiOnly
        }
    }

    override suspend fun setSemanticIndexingSchedule(schedule: FaceIndexingSchedule) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_INDEXING_SCHEDULE] = schedule.name
        }
    }

    override suspend fun setBoostCpuWhileCharging(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.BOOST_CPU_WHILE_CHARGING] = enabled
        }
    }

    override suspend fun setSemanticStartPending(pending: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_START_PENDING] = pending
        }
    }

    override suspend fun consumeSemanticStartPending(): Boolean {
        var pending = false
        dataStore.edit { preferences ->
            pending = preferences[PreferencesKey.SEMANTIC_START_PENDING] ?: false
            preferences[PreferencesKey.SEMANTIC_START_PENDING] = false
        }
        return pending
    }

    override suspend fun bumpSemanticGeneration() {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKey.SEMANTIC_GENERATION] ?: 0L
            preferences[PreferencesKey.SEMANTIC_GENERATION] = current + 1L
        }
    }

    override suspend fun setFaceVideoKeyframeVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.FACE_VIDEO_KEYFRAME_VERSION] = version
        }
    }

    override suspend fun setSemanticVideoKeyframeVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[PreferencesKey.SEMANTIC_VIDEO_KEYFRAME_VERSION] = version
        }
    }

    override suspend fun appendSemanticAutoRunLog(entry: String) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKey.SEMANTIC_AUTO_RUN_LOG]
                ?.lines()
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            preferences[PreferencesKey.SEMANTIC_AUTO_RUN_LOG] =
                (listOf(entry) + current).take(10).joinToString("\n")
        }
    }

}