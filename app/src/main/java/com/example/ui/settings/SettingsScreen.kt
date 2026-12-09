package com.example.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.AudioSourceOption
import com.example.camera.GridMode
import com.example.devicecapabilities.CameraLensRole
import com.example.settings.PreviewQuality
import com.example.ui.AppScreen
import com.example.ui.CinemaUiState
import com.example.ui.CinemaViewModel
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaCharcoal
import com.example.ui.theme.CinemaDanger
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaEmerald
import com.example.ui.theme.CinemaOutline
import com.example.ui.theme.CinemaTextSecondary
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import com.example.video.BitratePreset
import com.example.video.VideoCodecType
import com.example.video.VideoFps
import com.example.video.VideoResolution
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    BackHandler { viewModel.navigateTo(AppScreen.CAMERA) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = state.settings
    var showResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(
                onClick = { viewModel.navigateTo(AppScreen.CAMERA) },
                modifier = Modifier.size(48.dp).testTag("settings_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = CinemaWhite)
            }
            Column {
                Text("Cinema Settings", style = MaterialTheme.typography.headlineSmall, color = CinemaWhite)
                Text("V60 Cinema Pro · Vivo V60e Optimization", style = MaterialTheme.typography.bodySmall, color = CinemaTextSecondary)
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Device Capability Report Card
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ElectricBlueContainer)
                        .border(1.dp, ElectricBlue, RoundedCornerShape(14.dp))
                        .clickable { viewModel.navigateTo(AppScreen.CAPABILITY_REPORT) }
                        .padding(14.dp)
                        .testTag("open_capability_report_button")
                ) {
                    Icon(Icons.Default.DeveloperBoard, null, tint = ElectricBlue, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "DEVICE CAPABILITY REPORT",
                            style = MaterialTheme.typography.titleSmall,
                            color = CinemaWhite,
                            fontWeight = FontWeight.Bold
                        )
                        val count = state.capabilityReport?.lenses?.size ?: 0
                        Text(
                            "Inspect $count detected Camera2 sensors, encoders, ISO & FPS limits",
                            style = MaterialTheme.typography.bodySmall,
                            color = CinemaWhite.copy(alpha = 0.82f)
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = CinemaWhite)
                }
            }

            // Storage & Thermal Health Card
            item {
                SettingsCard("STORAGE & THERMAL HEALTH") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storage, null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Available: ${"%.1f".format(state.storageInfo.availableGb)} GB",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinemaWhite
                            )
                            Text(
                                s.saveLocationLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = CinemaTextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { state.storageInfo.usedFraction },
                        color = ElectricBlue,
                        trackColor = CinemaElevated,
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Thermostat,
                            null,
                            tint = if (state.thermalLevel.shouldWarn) CinemaAmber else CinemaEmerald,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Thermal Status: ${state.thermalLevel.label}" +
                                if (state.batteryTempC > 0f) " (${"%.1f".format(state.batteryTempC)}°C)" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinemaWhite
                        )
                    }
                    if (s.enableBatteryOptimizationBanner && !state.isBatteryOptimizationIgnored) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CinemaAmber.copy(alpha = 0.14f))
                                .border(1.dp, CinemaAmber.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .clickable {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }
                                }
                                .padding(10.dp)
                        ) {
                            Icon(Icons.Default.BatteryAlert, null, tint = CinemaAmber, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Battery Optimization Active", style = MaterialTheme.typography.labelMedium, color = CinemaAmber)
                                Text(
                                    "Tap to exempt V60 Cinema Pro for uninterrupted long 4K takes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CinemaWhite.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }

            // Video & Camera Defaults
            item {
                SettingsCard("CAMERA & VIDEO DEFAULTS") {
                    ChoiceSettingRow(
                        title = "Default Camera",
                        options = listOf(CameraLensRole.REAR_MAIN, CameraLensRole.REAR_ULTRA_WIDE, CameraLensRole.FRONT),
                        selected = s.defaultLensRole,
                        labelOf = { it.label }
                    ) { role ->
                        scope.launch { viewModel.settingsRepo.updateDefaultLens(role) }
                    }

                    ChoiceSettingRow(
                        title = "Default Resolution",
                        options = VideoResolution.entries,
                        selected = s.defaultResolution,
                        labelOf = { it.shortLabel }
                    ) { res ->
                        scope.launch { viewModel.settingsRepo.updateDefaultResolution(res) }
                        viewModel.updateVideoResolution(res)
                    }

                    ChoiceSettingRow(
                        title = "Default Frame Rate",
                        options = listOf(VideoFps.FPS_24, VideoFps.FPS_30, VideoFps.FPS_60),
                        selected = s.defaultFps,
                        labelOf = { it.label }
                    ) { fps ->
                        scope.launch { viewModel.settingsRepo.updateDefaultFps(fps) }
                        viewModel.updateVideoFps(fps)
                    }

                    ChoiceSettingRow(
                        title = "Video Bitrate Preset",
                        options = BitratePreset.entries,
                        selected = s.bitratePreset,
                        labelOf = { "${it.label} (${it.targetBitrateMbps(s.defaultResolution)}M)" }
                    ) { preset ->
                        viewModel.updateBitratePreset(preset)
                    }

                    ChoiceSettingRow(
                        title = "Video Codec",
                        options = VideoCodecType.entries,
                        selected = s.videoCodec,
                        labelOf = { it.label }
                    ) { codec ->
                        viewModel.updateVideoCodec(codec)
                    }

                    SwitchSettingRow(
                        title = "OIS + EIS Stabilization",
                        subtitle = "Enable hardware optical & video stabilization where supported",
                        checked = s.enableOisEis
                    ) { enabled ->
                        scope.launch { viewModel.settingsRepo.updateStabilization(enabled) }
                    }
                }
            }

            // Audio Settings
            item {
                SettingsCard("PRO AUDIO SETTINGS") {
                    ChoiceSettingRow(
                        title = "Microphone Source",
                        options = AudioSourceOption.entries,
                        selected = s.audioSource,
                        labelOf = { it.label.substringBefore(" (") }
                    ) { src ->
                        viewModel.updateAudioSource(src)
                    }
                    SwitchSettingRow(
                        title = "Stereo Audio Recording",
                        subtitle = "Capture 48kHz stereo AAC when microphone supports dual channels",
                        checked = s.stereoAudio
                    ) { viewModel.updateStereoAudio(it) }

                    SwitchSettingRow(
                        title = "Wind Noise Reduction",
                        subtitle = "Hardware NoiseSuppressor DSP filtering when available",
                        checked = s.windNoiseReduction
                    ) { viewModel.updateWindReduction(it) }

                    ChoiceSettingRow(
                        title = "AAC Audio Bitrate",
                        options = listOf(128, 192, 256, 320),
                        selected = s.audioBitrateKbps,
                        labelOf = { "${it} kbps" }
                    ) { viewModel.updateAudioBitrate(it) }
                }
            }

            // Viewfinder & Warnings
            item {
                SettingsCard("VIEWFINDER & SAFETY") {
                    ChoiceSettingRow(
                        title = "Composition Grid",
                        options = GridMode.entries,
                        selected = s.gridMode,
                        labelOf = { it.label }
                    ) { mode ->
                        scope.launch { viewModel.settingsRepo.updateGridMode(mode) }
                    }
                    SwitchSettingRow(
                        title = "Electronic Horizon Level",
                        subtitle = "Real-time gyroscope/gravity pitch and roll indicator",
                        checked = s.showElectronicLevel
                    ) { enabled ->
                        scope.launch { viewModel.settingsRepo.updateShowLevel(enabled) }
                    }
                    ChoiceSettingRow(
                        title = "Preview Quality",
                        options = PreviewQuality.entries,
                        selected = s.previewQuality,
                        labelOf = { it.label }
                    ) { viewModel.updatePreviewQuality(it) }

                    SwitchSettingRow(
                        title = "Thermal Performance Warnings",
                        subtitle = "Notify and offer 1080p 30 FPS downgrade if device heats up",
                        checked = s.enableThermalWarnings
                    ) { enabled ->
                        scope.launch { viewModel.settingsRepo.updateThermalWarnings(enabled) }
                    }
                }
            }

            // Reset Settings Button
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CinemaDanger.copy(alpha = 0.14f))
                        .border(1.dp, CinemaDanger.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable { showResetDialog = true }
                        .padding(14.dp)
                        .testTag("reset_settings_button")
                ) {
                    Icon(Icons.Default.RestartAlt, null, tint = CinemaDanger)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset All Settings to Defaults", style = MaterialTheme.typography.titleSmall, color = CinemaDanger)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = CinemaCharcoal,
            title = { Text("Reset Cinema Settings?", color = CinemaWhite) },
            text = {
                Text(
                    "Restore default resolution, codec, audio, grid, and custom presets?",
                    color = CinemaTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resetAllSettings()
                    showResetDialog = false
                }) { Text("Reset", color = CinemaDanger) }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel", color = CinemaTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CinemaCharcoal)
            .border(1.dp, CinemaOutline, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = ElectricBlue,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun <T> ChoiceSettingRow(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = CinemaWhite)
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            options.take(4).forEach { opt ->
                val isSel = opt == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) ElectricBlue else CinemaElevated)
                        .border(1.dp, if (isSel) ElectricBlue else CinemaOutline, RoundedCornerShape(8.dp))
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = labelOf(opt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) CinemaWhite else CinemaTextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = CinemaWhite)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = CinemaTextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = CinemaWhite, checkedTrackColor = ElectricBlue)
        )
    }
}
