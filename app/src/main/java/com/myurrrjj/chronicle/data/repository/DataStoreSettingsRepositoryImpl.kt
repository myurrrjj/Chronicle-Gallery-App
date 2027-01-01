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
import com.myurrrjj.chronicle.domain.model.GalleryViewMode
import com.myurrrjj.chronicle.domain.model.IndexingPreferences
import com.myurrrjj.chronicle.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

class DataStoreSettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {
    private object Keys {
        val AUTO_PLAY_VIDEOS = booleanPreferencesKey("auto_play_videos")
        val VIDEO_SEEK_SECONDS = intPreferencesKey("video_seek_seconds")
        val DEFAULT_VIEW_MODE = stringPreferencesKey("default_view_mode")

        val PAUSE_ON_LOW_BATTERY = booleanPreferencesKey("indexing_pause_low_battery")
        val PAUSE_ON_LOW_STORAGE = booleanPreferencesKey("indexing_pause_low_storage")
        val BOOST_WHILE_CHARGING = booleanPreferencesKey("indexing_boost_while_charging")

        val LEGACY_PAUSE_ON_LOW_BATTERY = booleanPreferencesKey("face_indexing_pause_low_battery")
        val LEGACY_PAUSE_ON_LOW_STORAGE = booleanPreferencesKey("face_indexing_pause_low_storage")
        val LEGACY_BOOST_WHILE_CHARGING = booleanPreferencesKey("boost_cpu_while_charging")

        val SEMANTIC_SEARCH_ENABLED = booleanPreferencesKey("semantic_search_enabled")
        val SEMANTIC_DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("semantic_download_wifi_only")
        val SEMANTIC_START_PENDING = booleanPreferencesKey("semantic_start_pending")
        val SEMANTIC_GENERATION = longPreferencesKey("semantic_generation")
        val FACE_VIDEO_KEYFRAME_VERSION = intPreferencesKey("face_video_keyframe_version")
        val SEMANTIC_VIDEO_KEYFRAME_VERSION = intPreferencesKey("semantic_video_keyframe_version")
    }

    override val settings: Flow<AppSettings> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }.map { preferences ->
        val viewMode = runCatching {
            GalleryViewMode.valueOf(
                preferences[Keys.DEFAULT_VIEW_MODE] ?: GalleryViewMode.DAY.name
            )
        }.getOrDefault(GalleryViewMode.DAY)

        AppSettings(
            autoPlayVideo = preferences[Keys.AUTO_PLAY_VIDEOS] ?: true,
            videoSeekSeconds = preferences[Keys.VIDEO_SEEK_SECONDS] ?: 5,
            defaultGalleryViewMode = viewMode,
            indexing = IndexingPreferences(
                pauseOnLowBattery = preferences[Keys.PAUSE_ON_LOW_BATTERY]
                    ?: preferences[Keys.LEGACY_PAUSE_ON_LOW_BATTERY] ?: true,
                pauseOnLowStorage = preferences[Keys.PAUSE_ON_LOW_STORAGE]
                    ?: preferences[Keys.LEGACY_PAUSE_ON_LOW_STORAGE] ?: true,
                boostWhileCharging = preferences[Keys.BOOST_WHILE_CHARGING]
                    ?: preferences[Keys.LEGACY_BOOST_WHILE_CHARGING] ?: false
            ),
            semanticSearchEnabled = preferences[Keys.SEMANTIC_SEARCH_ENABLED] ?: false,
            semanticDownloadWifiOnly = preferences[Keys.SEMANTIC_DOWNLOAD_WIFI_ONLY] ?: true,
            semanticStartPending = preferences[Keys.SEMANTIC_START_PENDING] ?: false,
            semanticGeneration = preferences[Keys.SEMANTIC_GENERATION] ?: 0L,
            faceVideoKeyframeVersion = preferences[Keys.FACE_VIDEO_KEYFRAME_VERSION] ?: 1,
            semanticVideoKeyframeVersion = preferences[Keys.SEMANTIC_VIDEO_KEYFRAME_VERSION] ?: 1
        )
    }

    override suspend fun updateAutoPlayVideos(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PLAY_VIDEOS] = enabled }
    }

    override suspend fun updateVideoSeekSeconds(seconds: Int) {
        dataStore.edit { it[Keys.VIDEO_SEEK_SECONDS] = seconds }
    }

    override suspend fun updateDefaultGalleryViewMode(viewMode: GalleryViewMode) {
        dataStore.edit { it[Keys.DEFAULT_VIEW_MODE] = viewMode.name }
    }

    override suspend fun setPauseOnLowBattery(enabled: Boolean) {
        dataStore.edit { it[Keys.PAUSE_ON_LOW_BATTERY] = enabled }
    }

    override suspend fun setPauseOnLowStorage(enabled: Boolean) {
        dataStore.edit { it[Keys.PAUSE_ON_LOW_STORAGE] = enabled }
    }

    override suspend fun setBoostWhileCharging(enabled: Boolean) {
        dataStore.edit { it[Keys.BOOST_WHILE_CHARGING] = enabled }
    }

    override suspend fun setSemanticSearchEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.SEMANTIC_SEARCH_ENABLED] = enabled }
    }

    override suspend fun setSemanticDownloadWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { it[Keys.SEMANTIC_DOWNLOAD_WIFI_ONLY] = wifiOnly }
    }

    override suspend fun setSemanticStartPending(pending: Boolean) {
        dataStore.edit { it[Keys.SEMANTIC_START_PENDING] = pending }
    }

    override suspend fun consumeSemanticStartPending(): Boolean {
        var pending = false
        dataStore.edit { preferences ->
            pending = preferences[Keys.SEMANTIC_START_PENDING] ?: false
            preferences[Keys.SEMANTIC_START_PENDING] = false
        }
        return pending
    }

    override suspend fun bumpSemanticGeneration() {
        dataStore.edit { preferences ->
            val current = preferences[Keys.SEMANTIC_GENERATION] ?: 0L
            preferences[Keys.SEMANTIC_GENERATION] = current + 1L
        }
    }

    override suspend fun setFaceVideoKeyframeVersion(version: Int) {
        dataStore.edit { it[Keys.FACE_VIDEO_KEYFRAME_VERSION] = version }
    }

    override suspend fun setSemanticVideoKeyframeVersion(version: Int) {
        dataStore.edit { it[Keys.SEMANTIC_VIDEO_KEYFRAME_VERSION] = version }
    }
}