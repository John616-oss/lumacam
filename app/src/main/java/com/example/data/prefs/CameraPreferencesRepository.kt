package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExportFormat
import com.example.model.LmcFilter
import com.example.model.VideoQualityOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cameraPrefsStore: DataStore<Preferences> by preferencesDataStore(
    name = "lumacam_pro_settings"
)

data class CameraSettings(
    val gridLinesEnabled: Boolean = true,
    val levelerEnabled: Boolean = true,
    val histogramEnabled: Boolean = true,
    val watermarkEnabled: Boolean = false,
    val autoCloudBackup: Boolean = true,
    val nightBurstFrames: Int = 5,
    val defaultFilter: LmcFilter = LmcFilter.LEICA_NATURAL,
    val defaultExportFormat: ExportFormat = ExportFormat.JPEG,
    val videoQuality: VideoQualityOption = VideoQualityOption.FHD_1080,
    val videoStabilizationEnabled: Boolean = true,
    val hdrPlusEnabled: Boolean = true,
    val clarityEnhanceEnabled: Boolean = true,
    val timerSeconds: Int = 0
)

class CameraPreferencesRepository(private val context: Context) {

    private object Keys {
        val GRID = booleanPreferencesKey("grid_enabled")
        val LEVELER = booleanPreferencesKey("leveler_enabled")
        val HISTOGRAM = booleanPreferencesKey("histogram_enabled")
        val WATERMARK = booleanPreferencesKey("watermark_enabled")
        val AUTO_BACKUP = booleanPreferencesKey("auto_cloud_backup")
        val NIGHT_FRAMES = intPreferencesKey("night_burst_frames")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val EXPORT_FORMAT = stringPreferencesKey("export_format")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val VIDEO_STABILIZATION = booleanPreferencesKey("video_stabilization_enabled")
        val HDR_PLUS = booleanPreferencesKey("hdr_plus_enabled")
        val CLARITY_ENHANCE = booleanPreferencesKey("clarity_enhance_enabled")
        val TIMER_SECONDS = intPreferencesKey("timer_seconds")
    }

    val settingsFlow: Flow<CameraSettings> = context.cameraPrefsStore.data.map { prefs ->
        CameraSettings(
            gridLinesEnabled = prefs[Keys.GRID] ?: true,
            levelerEnabled = prefs[Keys.LEVELER] ?: true,
            histogramEnabled = prefs[Keys.HISTOGRAM] ?: true,
            watermarkEnabled = prefs[Keys.WATERMARK] ?: false,
            autoCloudBackup = prefs[Keys.AUTO_BACKUP] ?: true,
            nightBurstFrames = (prefs[Keys.NIGHT_FRAMES] ?: 5).coerceIn(3, 8),
            defaultFilter = LmcFilter.fromId(prefs[Keys.DEFAULT_FILTER]),
            defaultExportFormat = ExportFormat.entries.firstOrNull {
                it.name == prefs[Keys.EXPORT_FORMAT]
            } ?: ExportFormat.JPEG,
            videoQuality = VideoQualityOption.entries.firstOrNull {
                it.name == prefs[Keys.VIDEO_QUALITY]
            } ?: VideoQualityOption.FHD_1080,
            videoStabilizationEnabled = prefs[Keys.VIDEO_STABILIZATION] ?: true,
            hdrPlusEnabled = prefs[Keys.HDR_PLUS] ?: true,
            clarityEnhanceEnabled = prefs[Keys.CLARITY_ENHANCE] ?: true,
            timerSeconds = when (prefs[Keys.TIMER_SECONDS] ?: 0) {
                3 -> 3
                10 -> 10
                else -> 0
            }
        )
    }

    suspend fun setGridEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.GRID] = enabled }
    }

    suspend fun setLevelerEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.LEVELER] = enabled }
    }

    suspend fun setHistogramEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.HISTOGRAM] = enabled }
    }

    suspend fun setWatermarkEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.WATERMARK] = enabled }
    }

    suspend fun setAutoCloudBackup(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.AUTO_BACKUP] = enabled }
    }

    suspend fun setNightBurstFrames(frames: Int) {
        context.cameraPrefsStore.edit { it[Keys.NIGHT_FRAMES] = frames.coerceIn(3, 8) }
    }

    suspend fun setExportFormat(format: ExportFormat) {
        context.cameraPrefsStore.edit { it[Keys.EXPORT_FORMAT] = format.name }
    }

    suspend fun setVideoQuality(quality: VideoQualityOption) {
        context.cameraPrefsStore.edit { it[Keys.VIDEO_QUALITY] = quality.name }
    }

    suspend fun setVideoStabilizationEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.VIDEO_STABILIZATION] = enabled }
    }

    suspend fun setHdrPlusEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.HDR_PLUS] = enabled }
    }

    suspend fun setClarityEnhanceEnabled(enabled: Boolean) {
        context.cameraPrefsStore.edit { it[Keys.CLARITY_ENHANCE] = enabled }
    }

    suspend fun setTimerSeconds(seconds: Int) {
        val sanitized = when (seconds) {
            3 -> 3
            10 -> 10
            else -> 0
        }
        context.cameraPrefsStore.edit { it[Keys.TIMER_SECONDS] = sanitized }
    }
}
