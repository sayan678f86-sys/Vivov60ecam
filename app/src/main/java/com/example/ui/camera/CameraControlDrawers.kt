package com.example.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioSourceOption
import com.example.camera.ManualControlsState
import com.example.cinematic.BokehAperturePreset
import com.example.cinematic.BokehStyle
import com.example.devicecapabilities.SupportStatus
import com.example.photo.PhotoTimerOption
import com.example.ui.CinemaUiState
import com.example.ui.CinemaViewModel
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaCharcoal
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaEmerald
import com.example.ui.theme.CinemaOutline
import com.example.ui.theme.CinemaTextMuted
import com.example.ui.theme.CinemaTextSecondary
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import com.example.ui.theme.HudGlassStrong
import com.example.video.BitratePreset
import com.example.video.TimeLapseInterval
import com.example.video.VideoCodecType
import com.example.video.VideoFps
import com.example.video.VideoResolution
import kotlin.math.roundToInt

@Composable
fun CinemaDrawerContainer(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(HudGlassStrong)
            .border(1.dp, CinemaOutline, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = CinemaWhite,
                    fontWeight = FontWeight.SemiBold
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(36.dp).testTag("close_drawer_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Panel",
                    tint = CinemaTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
}

@Composable
fun ManualProDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val lens = state.activeLens
    val manual = state.manualControls
    var selectedParam by remember { mutableStateOf("ISO") }

    val supportsManualSensor = lens?.supportsManualSensor == true
    val supportsManualWb = lens?.supportsManualPostProcessing == true
    val supportsManualFocus = lens?.supportsManualFocus == true

    CinemaDrawerContainer(
        title = "PRO MANUAL CONTROLS",
        subtitle = "Live: ISO ${state.sensorTelemetry.activeIso} · ${state.sensorTelemetry.formattedLiveShutter}",
        onClose = onClose
    ) {
        // Parameter selector row
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            ManualParamTab("ISO", manual.formattedIso, selectedParam == "ISO", supportsManualSensor) {
                selectedParam = "ISO"
            }
            ManualParamTab("SHUTTER", manual.formattedShutter, selectedParam == "SHUTTER", supportsManualSensor) {
                selectedParam = "SHUTTER"
            }
            ManualParamTab("WB", manual.formattedKelvin, selectedParam == "WB", supportsManualWb) {
                selectedParam = "WB"
            }
            ManualParamTab(
                "FOCUS",
                if (manual.focusAuto) "AF" else "MF ${(manual.focusDistanceNormalized * 100).roundToInt()}%",
                selectedParam == "FOCUS",
                supportsManualFocus
            ) {
                selectedParam = "FOCUS"
            }
            val evVal = manual.exposureCompIndex * (lens?.exposureCompStep ?: 0.33f)
            ManualParamTab(
                "EV",
                if (evVal >= 0f) "+${"%.1f".format(evVal)}" else "${"%.1f".format(evVal)}",
                selectedParam == "EV",
                lens?.exposureCompRange != null
            ) {
                selectedParam = "EV"
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Active parameter controls
        when (selectedParam) {
            "ISO" -> {
                if (!supportsManualSensor) {
                    UnsupportedInlineNote("Manual ISO is not exposed by this camera sensor")
                } else {
                    val range = lens?.isoRange
                    val isos = ManualControlsState.STANDARD_ISOS.filter {
                        range == null || (it >= range.lower && it <= range.upper)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            OptionChip("AUTO", manual.isoAuto) {
                                viewModel.updateManualControls { it.copy(isoAuto = true) }
                            }
                        }
                        items(isos) { iso ->
                            OptionChip(iso.toString(), !manual.isoAuto && manual.isoValue == iso) {
                                viewModel.updateManualControls { it.copy(isoAuto = false, isoValue = iso) }
                            }
                        }
                    }
                }
            }
            "SHUTTER" -> {
                if (!supportsManualSensor) {
                    UnsupportedInlineNote("Manual Shutter Speed is not exposed by this camera sensor")
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            OptionChip("AUTO", manual.shutterAuto) {
                                viewModel.updateManualControls { it.copy(shutterAuto = true) }
                            }
                        }
                        items(ManualControlsState.STANDARD_SHUTTERS) { denom ->
                            OptionChip("1/$denom", !manual.shutterAuto && manual.shutterDenominator == denom) {
                                viewModel.updateManualControls {
                                    it.copy(shutterAuto = false, shutterDenominator = denom)
                                }
                            }
                        }
                    }
                }
            }
            "WB" -> {
                if (!supportsManualWb) {
                    UnsupportedInlineNote("Hardware RGGB White Balance matrix unavailable on this lens")
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            OptionChip("AUTO", manual.whiteBalanceAuto) {
                                viewModel.updateManualControls { it.copy(whiteBalanceAuto = true) }
                            }
                        }
                        items(ManualControlsState.STANDARD_KELVINS) { k ->
                            OptionChip("${k}K", !manual.whiteBalanceAuto && manual.kelvin == k) {
                                viewModel.updateManualControls {
                                    it.copy(whiteBalanceAuto = false, kelvin = k)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    CompactSlider(
                        label = "Custom Kelvin",
                        valueText = "${manual.kelvin}K",
                        value = manual.kelvin.toFloat(),
                        range = 2400f..8000f
                    ) { k ->
                        viewModel.updateManualControls {
                            it.copy(whiteBalanceAuto = false, kelvin = (k / 100f).roundToInt() * 100)
                        }
                    }
                }
            }
            "FOCUS" -> {
                if (!supportsManualFocus) {
                    UnsupportedInlineNote("Lens does not support calibrated manual focus distance")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OptionChip("AF", manual.focusAuto) {
                            viewModel.updateManualControls { it.copy(focusAuto = true) }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OptionChip("MF", !manual.focusAuto) {
                            viewModel.updateManualControls { it.copy(focusAuto = false) }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (manual.focusAuto) "Continuous Autofocus" else "∞  ←  Focus Plane  →  Macro",
                            style = MaterialTheme.typography.bodySmall,
                            color = CinemaTextSecondary
                        )
                    }
                    if (!manual.focusAuto) {
                        CompactSlider(
                            label = "Focus Distance",
                            valueText = "${(manual.focusDistanceNormalized * 100).roundToInt()}%",
                            value = manual.focusDistanceNormalized,
                            range = 0f..1f
                        ) { v ->
                            viewModel.updateManualControls { it.copy(focusAuto = false, focusDistanceNormalized = v) }
                        }
                    }
                }
            }
            "EV" -> {
                val range = lens?.exposureCompRange
                if (range == null) {
                    UnsupportedInlineNote("Exposure compensation unavailable")
                } else {
                    val ev = manual.exposureCompIndex * (lens.exposureCompStep)
                    CompactSlider(
                        label = "Exposure Compensation",
                        valueText = if (ev >= 0f) "+${"%.1f".format(ev)} EV" else "${"%.1f".format(ev)} EV",
                        value = manual.exposureCompIndex.toFloat(),
                        range = range.lower.toFloat()..range.upper.toFloat()
                    ) { v ->
                        viewModel.updateManualControls {
                            it.copy(isoAuto = true, shutterAuto = true, exposureCompIndex = v.roundToInt())
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Assist tools row: AE-L, AF-L, Histogram, Zebra, Peaking
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            ToggleAssistChip(
                label = "AE-L",
                active = manual.aeLocked,
                icon = if (manual.aeLocked) Icons.Default.Lock else Icons.Default.LockOpen
            ) {
                viewModel.updateManualControls { it.copy(aeLocked = !it.aeLocked) }
            }
            ToggleAssistChip(
                label = "AF-L",
                active = manual.afLocked,
                icon = if (manual.afLocked) Icons.Default.Lock else Icons.Default.LockOpen
            ) {
                viewModel.updateManualControls { it.copy(afLocked = !it.afLocked) }
            }
            ToggleAssistChip("HISTO", manual.showHistogram) {
                viewModel.updateManualControls { it.copy(showHistogram = !it.showHistogram) }
            }
            ToggleAssistChip("ZEBRA", manual.showZebra) {
                viewModel.updateManualControls { it.copy(showZebra = !it.showZebra) }
            }
            ToggleAssistChip("PEAK", manual.showFocusPeaking) {
                viewModel.updateManualControls { it.copy(showFocusPeaking = !it.showFocusPeaking) }
            }
        }
    }
}

@Composable
fun ColorFilterDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    var showFineTune by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }
    var activeSliderKey by remember { mutableStateOf("INTENSITY") }

    CinemaDrawerContainer(
        title = "CINEMATIC COLOR SCIENCE",
        subtitle = "${state.activePreset.name} · ${state.activePreset.description}",
        onClose = onClose
    ) {
        // Preset carousel
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.allPresets, key = { it.id }) { preset ->
                val selected = state.activePreset.id == preset.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) ElectricBlueContainer else CinemaCharcoal)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) ElectricBlue else CinemaOutline,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.selectPreset(preset) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.shortName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) CinemaWhite else CinemaTextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                    if (preset.isCustom) {
                        Text(
                            text = "CUSTOM",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            color = ElectricBlue
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Intensity + Fine Tune + Save Preset row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OptionChip(
                label = if (showFineTune) "Hide Sliders" else "Fine-Tune",
                selected = showFineTune,
                icon = Icons.Default.Tune
            ) { showFineTune = !showFineTune }

            OptionChip(
                label = "Save Preset",
                selected = false,
                icon = Icons.Default.Add
            ) { showSaveDialog = true }

            if (state.activePreset.isCustom) {
                OptionChip("Delete", false) {
                    viewModel.deleteCustomPreset(state.activePreset.id)
                }
            }
        }

        if (showFineTune) {
            Spacer(modifier = Modifier.height(6.dp))
            val keys = listOf(
                "INTENSITY" to "Intensity",
                "CONTRAST" to "Contrast",
                "SAT" to "Saturation",
                "TEMP" to "Temp",
                "TINT" to "Tint",
                "HIGHLIGHTS" to "Highlights",
                "SHADOWS" to "Shadows",
                "FADE" to "Fade",
                "SHARP" to "Sharpness"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(keys) { (k, label) ->
                    OptionChip(label, activeSliderKey == k) { activeSliderKey = k }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            val g = state.colorGrading
            when (activeSliderKey) {
                "INTENSITY" -> CompactSlider("Intensity", "${(g.intensity * 100).roundToInt()}%", g.intensity, 0f..1f) { v ->
                    viewModel.updateColorGrading { it.copy(intensity = v) }
                }
                "CONTRAST" -> CompactSlider("Contrast", "${(g.contrast * 100).roundToInt()}", g.contrast, -0.5f..0.5f) { v ->
                    viewModel.updateColorGrading { it.copy(contrast = v) }
                }
                "SAT" -> CompactSlider("Saturation", "${(g.saturation * 100).roundToInt()}", g.saturation, -1f..1f) { v ->
                    viewModel.updateColorGrading { it.copy(saturation = v) }
                }
                "TEMP" -> CompactSlider("Temperature", "${(g.temperature * 100).roundToInt()}", g.temperature, -1f..1f) { v ->
                    viewModel.updateColorGrading { it.copy(temperature = v) }
                }
                "TINT" -> CompactSlider("Tint", "${(g.tint * 100).roundToInt()}", g.tint, -1f..1f) { v ->
                    viewModel.updateColorGrading { it.copy(tint = v) }
                }
                "HIGHLIGHTS" -> CompactSlider("Highlights", "${(g.highlights * 100).roundToInt()}", g.highlights, -0.5f..0.5f) { v ->
                    viewModel.updateColorGrading { it.copy(highlights = v) }
                }
                "SHADOWS" -> CompactSlider("Shadows", "${(g.shadows * 100).roundToInt()}", g.shadows, -0.5f..0.5f) { v ->
                    viewModel.updateColorGrading { it.copy(shadows = v) }
                }
                "FADE" -> CompactSlider("Film Fade", "${(g.fade * 100).roundToInt()}%", g.fade, 0f..0.35f) { v ->
                    viewModel.updateColorGrading { it.copy(fade = v) }
                }
                "SHARP" -> CompactSlider("Sharpness", "${(g.sharpness * 100).roundToInt()}%", g.sharpness, 0f..1f) { v ->
                    viewModel.updateColorGrading { it.copy(sharpness = v) }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = CinemaCharcoal,
            title = { Text("Save Custom Color Preset", color = CinemaWhite) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    singleLine = true,
                    label = { Text("Preset Name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.saveCurrentAsCustomPreset(presetNameInput)
                        presetNameInput = ""
                        showSaveDialog = false
                    }
                ) { Text("Save", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancel", color = CinemaTextSecondary)
                }
            }
        )
    }
}

@Composable
fun LogProfileDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val log = state.logConfig
    CinemaDrawerContainer(
        title = "LOG / FLAT RECORDING PROFILE",
        subtitle = if (log.isNativeSensorLog) "Native Sensor LOG Pipeline" else "Flat / Log-Style GPU Pipeline (Honest Tone-Mapped Flat)",
        onClose = onClose
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Enable Flat / Log-Style Recording", style = MaterialTheme.typography.bodyMedium, color = CinemaWhite)
                Text(
                    "Soft highlight roll-off, lifted shadows, neutral saturation, reduced sharpening",
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaTextSecondary
                )
            }
            Switch(
                checked = log.isLogEnabled,
                onCheckedChange = { viewModel.toggleLogProfile(it) },
                colors = SwitchDefaults.colors(checkedThumbColor = CinemaWhite, checkedTrackColor = ElectricBlue),
                modifier = Modifier.testTag("log_profile_switch")
            )
        }

        if (log.isLogEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Rec.709 Monitoring Preview LUT", style = MaterialTheme.typography.bodyMedium, color = CinemaWhite)
                    Text(
                        "Preview natural cinematic contrast while recorded MP4 stays Flat",
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaTextSecondary
                    )
                }
                Switch(
                    checked = log.isMonitoringLutEnabled,
                    onCheckedChange = { viewModel.toggleLogMonitoringLut(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = CinemaWhite, checkedTrackColor = ElectricBlue),
                    modifier = Modifier.testTag("log_monitor_lut_switch")
                )
            }
        }
    }
}

@Composable
fun CinematicBokehDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val blur = state.blurConfig
    CinemaDrawerContainer(
        title = "AI CINEMATIC PORTRAIT BOKEH",
        subtitle = buildString {
            append(if (blur.subjectDetected) "Subject locked" else "Searching for subject")
            if (blur.segmentationLatencyMs > 0L) append(" · ${blur.segmentationLatencyMs}ms")
            append(" · Visual blur presets")
        },
        onClose = onClose
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(BokehAperturePreset.entries) { preset ->
                OptionChip(preset.label, blur.aperturePreset == preset) {
                    viewModel.updateBlurConfig { it.copy(aperturePreset = preset) }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(BokehStyle.entries) { style ->
                OptionChip(style.label, blur.bokehStyle == style) {
                    viewModel.updateBlurConfig { it.copy(bokehStyle = style) }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        CompactSlider(
            label = "Blur Strength",
            valueText = "${(blur.blurStrengthMultiplier * 100).roundToInt()}%",
            value = blur.blurStrengthMultiplier,
            range = 0.3f..1.5f
        ) { v ->
            viewModel.updateBlurConfig { it.copy(blurStrengthMultiplier = v) }
        }
        CompactSlider(
            label = "Hair & Edge Refinement",
            valueText = "${(blur.edgeRefinement * 100).roundToInt()}%",
            value = blur.edgeRefinement,
            range = 0.0f..1.0f
        ) { v ->
            viewModel.updateBlurConfig { it.copy(edgeRefinement = v) }
        }

        blur.performanceNotice?.let { notice ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = CinemaAmber
            )
        }
    }
}

@Composable
fun ResolutionFpsDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val cfg = state.videoConfig
    val lens = state.activeLens
    val h265Supported = state.capabilityReport?.h265Encoder != null

    CinemaDrawerContainer(
        title = "VIDEO FORMAT & ENCODER",
        subtitle = "${cfg.resolution.shortLabel} · ${cfg.fps.label} · ${cfg.bitratePreset.targetBitrateMbps(cfg.resolution)} Mbps · ${cfg.codec.label}",
        onClose = onClose
    ) {
        Text("Resolution", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VideoResolution.entries.forEach { res ->
                val profile = lens?.videoProfiles?.firstOrNull {
                    it.width == res.width && it.height == res.height && it.fps == cfg.fps.fps
                }
                val supported = profile == null || profile.status != SupportStatus.NOT_SUPPORTED
                OptionChip(
                    label = res.shortLabel,
                    selected = cfg.resolution == res,
                    enabled = supported
                ) {
                    viewModel.updateVideoResolution(res)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text("Frame Rate", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(VideoFps.FPS_24, VideoFps.FPS_30, VideoFps.FPS_60).forEach { fps ->
                OptionChip(fps.label, cfg.fps == fps) {
                    viewModel.updateVideoFps(fps)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text("Target Bitrate (${cfg.resolution.shortLabel})", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BitratePreset.entries.forEach { preset ->
                val mbps = preset.targetBitrateMbps(cfg.resolution)
                OptionChip("${preset.label} ${mbps}M", cfg.bitratePreset == preset) {
                    viewModel.updateBitratePreset(preset)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text("Video Codec", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OptionChip("H.264 (AVC)", cfg.codec == VideoCodecType.H264) {
                viewModel.updateVideoCodec(VideoCodecType.H264)
            }
            OptionChip(
                label = if (h265Supported) "H.265 (HEVC)" else "H.265 (N/A)",
                selected = cfg.codec == VideoCodecType.H265,
                enabled = h265Supported
            ) {
                viewModel.updateVideoCodec(VideoCodecType.H265)
            }
        }

        if (cfg.isTimeLapse) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Time-Lapse Interval", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TimeLapseInterval.entries.forEach { iv ->
                    OptionChip(iv.label, cfg.timeLapseInterval == iv) {
                        viewModel.updateTimeLapseInterval(iv)
                    }
                }
            }
        }
    }
}

@Composable
fun PhotoProDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val lens = state.activeLens
    val photo = state.photoConfig
    CinemaDrawerContainer(
        title = "PRO PHOTO OPTIONS",
        subtitle = "Max sensor: ${lens?.maxPhotoSize?.width ?: 0}×${lens?.maxPhotoSize?.height ?: 0}",
        onClose = onClose
    ) {
        Text("Countdown Timer", style = MaterialTheme.typography.labelSmall, color = CinemaTextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PhotoTimerOption.entries.forEach { opt ->
                OptionChip(opt.label, photo.timer == opt) {
                    viewModel.updatePhotoConfig { it.copy(timer = opt) }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            OptionChip(
                label = if (lens?.supports200Mp == true) "200MP Mode" else "High-Res (N/A)",
                selected = photo.use200MpMode,
                enabled = lens?.supports200Mp == true
            ) {
                viewModel.updatePhotoConfig { it.copy(use200MpMode = !it.use200MpMode) }
            }
            OptionChip("Night Mode", photo.nightModeEnabled) {
                viewModel.updatePhotoConfig { it.copy(nightModeEnabled = !it.nightModeEnabled) }
            }
            OptionChip("Burst (4×)", photo.burstEnabled) {
                viewModel.updatePhotoConfig { it.copy(burstEnabled = !it.burstEnabled) }
            }
            OptionChip(
                label = if (lens?.supportsRawDng == true) "RAW DNG" else "RAW (N/A)",
                selected = photo.saveRawDngIfSupported,
                enabled = lens?.supportsRawDng == true
            ) {
                viewModel.updatePhotoConfig { it.copy(saveRawDngIfSupported = !it.saveRawDngIfSupported) }
            }
        }
    }
}

@Composable
fun AudioControlDrawer(
    state: CinemaUiState,
    viewModel: CinemaViewModel,
    onClose: () -> Unit
) {
    val s = state.settings
    val meter = state.audioMeter
    CinemaDrawerContainer(
        title = "PRO AUDIO MONITOR & INPUT",
        subtitle = "Active: ${meter.activeInputName} · ${"%.0f".format(meter.rmsDb)} dBFS · AAC ${s.audioBitrateKbps} kbps",
        onClose = onClose
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(AudioSourceOption.entries) { src ->
                val enabled = src != AudioSourceOption.EXTERNAL_MIC || meter.externalMicAvailable
                OptionChip(
                    label = if (src == AudioSourceOption.EXTERNAL_MIC && !meter.externalMicAvailable) "External (Unplugged)" else src.label,
                    selected = s.audioSource == src,
                    enabled = enabled
                ) {
                    viewModel.updateAudioSource(src)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionChip("Stereo", s.stereoAudio) { viewModel.updateStereoAudio(!s.stereoAudio) }
            OptionChip("Wind Cut", s.windNoiseReduction) { viewModel.updateWindReduction(!s.windNoiseReduction) }
            OptionChip("${s.audioBitrateKbps}k AAC", true) {
                val next = when (s.audioBitrateKbps) {
                    128 -> 192
                    192 -> 256
                    256 -> 320
                    else -> 128
                }
                viewModel.updateAudioBitrate(next)
            }
        }
    }
}

@Composable
private fun ManualParamTab(
    label: String,
    value: String,
    selected: Boolean,
    supported: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ElectricBlueContainer else CinemaCharcoal)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) ElectricBlue else CinemaOutline,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(enabled = supported, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (supported) CinemaTextSecondary else CinemaTextMuted
        )
        Text(
            text = if (supported) value else "N/A",
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) CinemaWhite else if (supported) CinemaWhite.copy(alpha = 0.85f) else CinemaTextMuted
        )
    }
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    !enabled -> CinemaCharcoal.copy(alpha = 0.5f)
                    selected -> ElectricBlue
                    else -> CinemaElevated
                }
            )
            .border(
                width = 1.dp,
                color = if (selected) ElectricBlue else CinemaOutline,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) CinemaWhite else CinemaTextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                !enabled -> CinemaTextMuted
                selected -> CinemaWhite
                else -> CinemaWhite.copy(alpha = 0.88f)
            }
        )
    }
}

@Composable
private fun ToggleAssistChip(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) CinemaEmerald.copy(alpha = 0.22f) else CinemaCharcoal)
            .border(
                width = 1.dp,
                color = if (active) CinemaEmerald else CinemaOutline,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) CinemaEmerald else CinemaTextSecondary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) CinemaEmerald else CinemaTextSecondary
        )
    }
}

@Composable
private fun CompactSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = CinemaTextSecondary)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CinemaWhite,
                activeTrackColor = ElectricBlue,
                inactiveTrackColor = CinemaOutline
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun UnsupportedInlineNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = CinemaAmber,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}
