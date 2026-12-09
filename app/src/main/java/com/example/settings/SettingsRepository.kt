package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.AudioSourceOption
import com.example.camera.GridMode
import com.example.devicecapabilities.CameraLensRole
import com.example.filters.CinematicPreset
import com.example.video.BitratePreset
import com.example.video.VideoCodecType
import com.example.video.VideoFps
import com.example.video.VideoResolution
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cinemaSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "v60_cinema_pro_settings"
)

enum class PreviewQuality(val label: String) {
    BALANCED("Balanced (1080p)"),
    HIGH("High Clarity")
}

data class CinemaSettings(
    val defaultLensRole: CameraLensRole = CameraLensRole.REAR_MAIN,
    val defaultResolution: VideoResolution = VideoResolution.FHD_1080P,
    val defaultFps: VideoFps = VideoFps.FPS_30,
    val bitratePreset: BitratePreset = BitratePreset.HIGH,
    val videoCodec: VideoCodecType = VideoCodecType.H264,
    val audioSource: AudioSourceOption = AudioSourceOption.AUTO,
    val stereoAudio: Boolean = true,
    val windNoiseReduction: Boolean = true,
    val audioBitrateKbps: Int = 192,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val showElectronicLevel: Boolean = true,
    val previewQuality: PreviewQuality = PreviewQuality.HIGH,
    val enableThermalWarnings: Boolean = true,
    val enableBatteryOptimizationBanner: Boolean = true,
    val enableOisEis: Boolean = true,
    val saveLocationLabel: String = "Movies/V60CINEMAPRO & Pictures/V60CINEMAPRO",
    val customPresets: List<CinematicPreset> = emptyList()
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_LENS = stringPreferencesKey("default_lens")
        val DEFAULT_RESOLUTION = stringPreferencesKey("default_resolution")
        val DEFAULT_FPS = stringPreferencesKey("default_fps")
        val BITRATE_PRESET = stringPreferencesKey("bitrate_preset")
        val VIDEO_CODEC = stringPreferencesKey("video_codec")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val STEREO_AUDIO = booleanPreferencesKey("stereo_audio")
        val WIND_REDUCTION = booleanPreferencesKey("wind_reduction")
        val AUDIO_BITRATE_KBPS = intPreferencesKey("audio_bitrate_kbps")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val SHOW_LEVEL = booleanPreferencesKey("show_level")
        val PREVIEW_QUALITY = stringPreferencesKey("preview_quality")
        val THERMAL_WARNINGS = booleanPreferencesKey("thermal_warnings")
        val BATTERY_BANNER = booleanPreferencesKey("battery_banner")
        val ENABLE_STABILIZATION = booleanPreferencesKey("enable_stabilization")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
    }

    val settingsFlow: Flow<CinemaSettings> = context.cinemaSettingsDataStore.data.map { prefs ->
        CinemaSettings(
            defaultLensRole = prefs[Keys.DEFAULT_LENS]?.let {
                runCatching { CameraLensRole.valueOf(it) }.getOrNull()
            } ?: CameraLensRole.REAR_MAIN,
            defaultResolution = prefs[Keys.DEFAULT_RESOLUTION]?.let {
                runCatching { VideoResolution.valueOf(it) }.getOrNull()
            } ?: VideoResolution.FHD_1080P,
            defaultFps = prefs[Keys.DEFAULT_FPS]?.let {
                runCatching { VideoFps.valueOf(it) }.getOrNull()
            } ?: VideoFps.FPS_30,
            bitratePreset = prefs[Keys.BITRATE_PRESET]?.let {
                runCatching { BitratePreset.valueOf(it) }.getOrNull()
            } ?: BitratePreset.HIGH,
            videoCodec = prefs[Keys.VIDEO_CODEC]?.let {
                runCatching { VideoCodecType.valueOf(it) }.getOrNull()
            } ?: VideoCodecType.H264,
            audioSource = prefs[Keys.AUDIO_SOURCE]?.let {
                runCatching { AudioSourceOption.valueOf(it) }.getOrNull()
            } ?: AudioSourceOption.AUTO,
            stereoAudio = prefs[Keys.STEREO_AUDIO] ?: true,
            windNoiseReduction = prefs[Keys.WIND_REDUCTION] ?: true,
            audioBitrateKbps = prefs[Keys.AUDIO_BITRATE_KBPS] ?: 192,
            gridMode = prefs[Keys.GRID_MODE]?.let {
                runCatching { GridMode.valueOf(it) }.getOrNull()
            } ?: GridMode.RULE_OF_THIRDS,
            showElectronicLevel = prefs[Keys.SHOW_LEVEL] ?: true,
            previewQuality = prefs[Keys.PREVIEW_QUALITY]?.let {
                runCatching { PreviewQuality.valueOf(it) }.getOrNull()
            } ?: PreviewQuality.HIGH,
            enableThermalWarnings = prefs[Keys.THERMAL_WARNINGS] ?: true,
            enableBatteryOptimizationBanner = prefs[Keys.BATTERY_BANNER] ?: true,
            enableOisEis = prefs[Keys.ENABLE_STABILIZATION] ?: true,
            customPresets = CinematicPreset.deserializeList(prefs[Keys.CUSTOM_PRESETS_JSON].orEmpty())
        )
    }

    suspend fun updateDefaultLens(role: CameraLensRole) {
        context.cinemaSettingsDataStore.edit { it[Keys.DEFAULT_LENS] = role.name }
    }

    suspend fun updateDefaultResolution(resolution: VideoResolution) {
        context.cinemaSettingsDataStore.edit { it[Keys.DEFAULT_RESOLUTION] = resolution.name }
    }

    suspend fun updateDefaultFps(fps: VideoFps) {
        context.cinemaSettingsDataStore.edit { it[Keys.DEFAULT_FPS] = fps.name }
    }

    suspend fun updateBitratePreset(preset: BitratePreset) {
        context.cinemaSettingsDataStore.edit { it[Keys.BITRATE_PRESET] = preset.name }
    }

    suspend fun updateVideoCodec(codec: VideoCodecType) {
        context.cinemaSettingsDataStore.edit { it[Keys.VIDEO_CODEC] = codec.name }
    }

    suspend fun updateAudioSource(source: AudioSourceOption) {
        context.cinemaSettingsDataStore.edit { it[Keys.AUDIO_SOURCE] = source.name }
    }

    suspend fun updateStereoAudio(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.STEREO_AUDIO] = enabled }
    }

    suspend fun updateWindReduction(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.WIND_REDUCTION] = enabled }
    }

    suspend fun updateAudioBitrate(kbps: Int) {
        context.cinemaSettingsDataStore.edit { it[Keys.AUDIO_BITRATE_KBPS] = kbps }
    }

    suspend fun updateGridMode(mode: GridMode) {
        context.cinemaSettingsDataStore.edit { it[Keys.GRID_MODE] = mode.name }
    }

    suspend fun updateShowLevel(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.SHOW_LEVEL] = enabled }
    }

    suspend fun updatePreviewQuality(quality: PreviewQuality) {
        context.cinemaSettingsDataStore.edit { it[Keys.PREVIEW_QUALITY] = quality.name }
    }

    suspend fun updateThermalWarnings(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.THERMAL_WARNINGS] = enabled }
    }

    suspend fun updateBatteryBanner(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.BATTERY_BANNER] = enabled }
    }

    suspend fun updateStabilization(enabled: Boolean) {
        context.cinemaSettingsDataStore.edit { it[Keys.ENABLE_STABILIZATION] = enabled }
    }

    suspend fun saveCustomPreset(preset: CinematicPreset) {
        context.cinemaSettingsDataStore.edit { prefs ->
            val current = CinematicPreset.deserializeList(prefs[Keys.CUSTOM_PRESETS_JSON].orEmpty())
            val updated = current.filterNot { it.id == preset.id } + preset
            prefs[Keys.CUSTOM_PRESETS_JSON] = CinematicPreset.serializeList(updated)
        }
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.cinemaSettingsDataStore.edit { prefs ->
            val current = CinematicPreset.deserializeList(prefs[Keys.CUSTOM_PRESETS_JSON].orEmpty())
            val updated = current.filterNot { it.id == presetId }
            prefs[Keys.CUSTOM_PRESETS_JSON] = CinematicPreset.serializeList(updated)
        }
    }

    suspend fun resetToDefaults() {
        context.cinemaSettingsDataStore.edit { it.clear() }
    }
}
