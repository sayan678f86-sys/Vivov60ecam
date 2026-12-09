package com.example.ui.camera

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HdrOn
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.CameraEnhance
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.rememberAsyncImagePainter
import com.example.camera.FlashMode
import com.example.camera.GridMode
import com.example.camera.ShootingMode
import com.example.devicecapabilities.CameraLensRole
import com.example.filters.BuiltInCinemaPresets
import com.example.ui.ActiveDrawer
import com.example.ui.AppScreen
import com.example.ui.CinemaUiState
import com.example.ui.CinemaViewModel
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaCharcoal
import com.example.ui.theme.CinemaOutline
import com.example.ui.theme.CinemaTextSecondary
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import com.example.ui.theme.HudGlass
import com.example.ui.theme.HudGlassStrong
import com.example.ui.theme.RecordCrimson
import com.example.video.RecordingState
import java.util.Locale

@Composable
fun CameraScreen(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    var previewWidthPx by remember { mutableIntStateOf(0) }
    var previewHeightPx by remember { mutableIntStateOf(0) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlack)
    ) {
        // 1. Full-bleed live native OpenGL ES camera preview Surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged {
                    previewWidthPx = it.width
                    previewHeightPx = it.height
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (previewWidthPx > 0 && previewHeightPx > 0) {
                            viewModel.tapToFocus(
                                normX = (offset.x / previewWidthPx).coerceIn(0f, 1f),
                                normY = (offset.y / previewHeightPx).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
                .pointerInput(state.activeLens?.cameraId) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            viewModel.setZoomRatio(state.zoomRatio * zoom)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { dragAccumY = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            dragAccumY += dragAmount
                            if (dragAccumY < -42f) {
                                viewModel.adjustTouchExposure(+1)
                                dragAccumY = 0f
                            } else if (dragAccumY > 42f) {
                                viewModel.adjustTouchExposure(-1)
                                dragAccumY = 0f
                            }
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                val rect = holder.surfaceFrame
                                val w = rect.width().takeIf { it > 0 } ?: width.coerceAtLeast(1)
                                val h = rect.height().takeIf { it > 0 } ?: height.coerceAtLeast(1)
                                viewModel.onPreviewSurfaceReady(holder.surface, w, h)
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int
                            ) {
                                if (width > 0 && height > 0) {
                                    viewModel.onPreviewSurfaceReady(holder.surface, width, height)
                                }
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                viewModel.onPreviewSurfaceDestroyed()
                            }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize().testTag("camera_preview_surface")
            )

            // Composition grid
            CompositionGridOverlay(gridMode = state.settings.gridMode)

            // Focus reticle + EV badge
            FocusReticleOverlay(
                focusPoint = state.focusPoint,
                exposureCompIndex = state.manualControls.exposureCompIndex,
                exposureStep = state.activeLens?.exposureCompStep ?: 0.33f,
                previewWidthPx = previewWidthPx,
                previewHeightPx = previewHeightPx
            )

            // Electronic Level Horizon centered subtly
            if (state.settings.showElectronicLevel) {
                ElectronicLevelIndicator(
                    levelState = state.levelState,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Countdown timer overlay
            if (state.countdownSecondsRemaining > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(116.dp)
                        .clip(CircleShape)
                        .background(HudGlassStrong)
                        .border(2.dp, ElectricBlue, CircleShape)
                ) {
                    Text(
                        text = state.countdownSecondsRemaining.toString(),
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 48.sp),
                        color = CinemaWhite
                    )
                }
            }
        }

        // Top subtle vignette gradient for crisp HUD contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                    )
                )
        )

        // Bottom cinema gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
        )

        // 2. TOP BAR & TELEMETRY HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .align(Alignment.TopCenter)
        ) {
            TopControlBar(state = state, viewModel = viewModel)

            Spacer(modifier = Modifier.height(6.dp))

            // Secondary pro telemetry strip
            TelemetryHudStrip(state = state, viewModel = viewModel)

            // Thermal protection alert if elevated
            if (state.settings.enableThermalWarnings && state.thermalLevel.shouldWarn) {
                Spacer(modifier = Modifier.height(6.dp))
                ThermalWarningBanner(
                    thermalLevel = state.thermalLevel,
                    tempC = state.batteryTempC,
                    onDowngrade = { viewModel.applyThermalDowngrade() }
                )
            }

            // Transient status toast banner
            AnimatedVisibility(
                visible = state.statusBanner != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                state.statusBanner?.let { msg ->
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .align(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(10.dp))
                            .background(HudGlassStrong)
                            .border(1.dp, ElectricBlue.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = CinemaWhite
                        )
                    }
                }
            }

            // Camera error message if hardware failed to open
            state.sensorTelemetry.errorMessage?.let { err ->
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(10.dp))
                        .background(RecordCrimson.copy(alpha = 0.25f))
                        .border(1.dp, RecordCrimson, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(text = err, style = MaterialTheme.typography.bodySmall, color = CinemaWhite)
                }
            }
        }

        // Live Histogram HUD (top-right under telemetry when enabled)
        if (state.manualControls.showHistogram) {
            LiveHistogramHud(
                bins = state.histogramBins,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 104.dp, end = 12.dp)
            )
        }

        // 3. BOTTOM INTERACTIVE DECK (Drawers + Quick Pro Bar + Lens + Modes + Shutter)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
        ) {
            // Active floating pro drawer
            AnimatedVisibility(visible = state.activeDrawer != ActiveDrawer.NONE) {
                Box(modifier = Modifier.padding(bottom = 8.dp)) {
                    when (state.activeDrawer) {
                        ActiveDrawer.MANUAL -> ManualProDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.FILTERS -> ColorFilterDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.LOG -> LogProfileDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.BOKEH -> CinematicBokehDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.RESOLUTION_FPS -> ResolutionFpsDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.PHOTO_PRO -> PhotoProDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.AUDIO -> AudioControlDrawer(state, viewModel) {
                            viewModel.toggleDrawer(ActiveDrawer.NONE)
                        }
                        ActiveDrawer.NONE -> Unit
                    }
                }
            }

            // Quick Pro Action Pills (Manual, Color, LOG, Bokeh, Audio, Photo Tools)
            if (!state.isRecording) {
                QuickProToolsRow(state = state, viewModel = viewModel)
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Optical Lens & Zoom Switcher (0.6x / 1x / 2x)
            LensSwitcherRow(state = state, viewModel = viewModel)

            Spacer(modifier = Modifier.height(8.dp))

            // 7 Shooting Modes Carousel
            if (!state.isRecording) {
                ShootingModeSelector(
                    activeMode = state.shootingMode,
                    onSelect = { viewModel.selectShootingMode(it) }
                )
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Shutter / Gallery / Camera Flip Deck
            BottomShutterDeck(state = state, viewModel = viewModel)
        }
    }
}

@Composable
private fun TopControlBar(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Flash toggle
        IconButton(
            onClick = { viewModel.cycleFlashMode() },
            modifier = Modifier.size(48.dp).testTag("flash_toggle_button")
        ) {
            val icon = when (state.flashMode) {
                FlashMode.OFF -> Icons.Default.FlashOff
                FlashMode.AUTO -> Icons.Default.FlashAuto
                FlashMode.ON -> Icons.Default.FlashOn
                FlashMode.TORCH -> Icons.Default.Highlight
            }
            Icon(
                imageVector = icon,
                contentDescription = "Toggle Flash Mode",
                tint = if (state.flashMode == FlashMode.OFF) CinemaWhite else CinemaAmber
            )
        }

        // HDR toggle
        IconButton(
            onClick = { viewModel.toggleHdr() },
            modifier = Modifier.size(48.dp).testTag("hdr_toggle_button")
        ) {
            Icon(
                imageVector = Icons.Default.HdrOn,
                contentDescription = "Toggle HDR",
                tint = if (state.photoConfig.hdrEnabled) ElectricBlue else CinemaWhite.copy(alpha = 0.72f)
            )
        }

        // Resolution & FPS Selector Pill
        val cfg = state.videoConfig
        val pillLabel = if (state.shootingMode.isVideoMode) {
            "${cfg.resolution.shortLabel} · ${cfg.fps.fps}P"
        } else {
            if (state.photoConfig.use200MpMode && state.activeLens?.supports200Mp == true) "200MP" else "PHOTO PRO"
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (state.activeDrawer == ActiveDrawer.RESOLUTION_FPS || state.activeDrawer == ActiveDrawer.PHOTO_PRO) {
                        ElectricBlueContainer
                    } else HudGlass
                )
                .border(
                    width = 1.dp,
                    color = if (state.activeDrawer == ActiveDrawer.RESOLUTION_FPS) ElectricBlue else CinemaOutline,
                    shape = RoundedCornerShape(20.dp)
                )
                .clickable(enabled = !state.isRecording) {
                    if (state.shootingMode.isVideoMode) {
                        viewModel.toggleDrawer(ActiveDrawer.RESOLUTION_FPS)
                    } else {
                        viewModel.toggleDrawer(ActiveDrawer.PHOTO_PRO)
                    }
                }
                .padding(horizontal = 14.dp, vertical = 7.dp)
                .testTag("resolution_fps_selector")
        ) {
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.labelLarge,
                color = CinemaWhite
            )
        }

        // Grid toggle
        IconButton(
            onClick = { viewModel.cycleGridMode() },
            modifier = Modifier.size(48.dp).testTag("grid_toggle_button")
        ) {
            Icon(
                imageVector = if (state.settings.gridMode == GridMode.NONE) Icons.Default.GridOff else Icons.Default.GridOn,
                contentDescription = "Toggle Grid",
                tint = if (state.settings.gridMode == GridMode.NONE) CinemaWhite.copy(alpha = 0.72f) else ElectricBlue
            )
        }

        // Settings button
        IconButton(
            onClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
            enabled = !state.isRecording,
            modifier = Modifier.size(48.dp).testTag("settings_button")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "Open Settings",
                tint = if (state.isRecording) CinemaTextSecondary else CinemaWhite
            )
        }
    }
}

@Composable
private fun TelemetryHudStrip(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        // Left: Recording timecode OR Format/Storage telemetry
        val rec = state.recordingState
        if (rec is RecordingState.Recording) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(RecordCrimson.copy(alpha = 0.90f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(CinemaWhite)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = formatTimecode(rec.durationMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = CinemaWhite
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${rec.actualBitrateMbps}M ${rec.codecLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CinemaWhite.copy(alpha = 0.9f)
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cfg = state.videoConfig
                val mins = state.storageInfo.estimatedRecordingMinutes(cfg.targetBitrateBps)
                HudBadge(
                    text = if (state.logConfig.isLogEnabled) state.logConfig.profileBadge else cfg.codec.label,
                    highlighted = state.logConfig.isLogEnabled
                )
                HudBadge(text = "${cfg.bitratePreset.targetBitrateMbps(cfg.resolution)}M · ${mins}m")
                if (state.activePreset.id != BuiltInCinemaPresets.NONE.id && !state.logConfig.isLogEnabled) {
                    HudBadge(text = state.activePreset.shortName, highlighted = true)
                }
            }
        }

        // Right: Live Audio VU meter in video modes
        if (state.shootingMode.isVideoMode && state.hasAudioPermission) {
            LiveAudioMeterHud(
                meter = state.audioMeter,
                modifier = Modifier.clickable(enabled = !state.isRecording) {
                    viewModel.toggleDrawer(ActiveDrawer.AUDIO)
                }
            )
        } else {
            HudBadge(
                text = "ISO ${state.sensorTelemetry.activeIso} · ${state.sensorTelemetry.formattedLiveShutter}",
                highlighted = !state.manualControls.isoAuto || !state.manualControls.shutterAuto
            )
        }
    }
}

@Composable
private fun HudBadge(text: String, highlighted: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlighted) ElectricBlueContainer else HudGlass)
            .border(
                width = 1.dp,
                color = if (highlighted) ElectricBlue else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) CinemaWhite else CinemaWhite.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun QuickProToolsRow(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        QuickToolPill(
            label = "PRO",
            icon = Icons.Default.Tune,
            active = state.activeDrawer == ActiveDrawer.MANUAL ||
                !state.manualControls.isoAuto || !state.manualControls.shutterAuto,
            tag = "drawer_manual_button"
        ) { viewModel.toggleDrawer(ActiveDrawer.MANUAL) }

        QuickToolPill(
            label = if (state.activePreset.id == BuiltInCinemaPresets.NONE.id) "LUT" else state.activePreset.shortName,
            icon = Icons.Default.ColorLens,
            active = state.activeDrawer == ActiveDrawer.FILTERS ||
                state.activePreset.id != BuiltInCinemaPresets.NONE.id,
            tag = "drawer_filters_button"
        ) { viewModel.toggleDrawer(ActiveDrawer.FILTERS) }

        if (state.shootingMode.isVideoMode) {
            QuickToolPill(
                label = if (state.logConfig.isLogEnabled) "LOG ON" else "LOG",
                icon = Icons.Outlined.MovieFilter,
                active = state.activeDrawer == ActiveDrawer.LOG || state.logConfig.isLogEnabled,
                tag = "drawer_log_button"
            ) { viewModel.toggleDrawer(ActiveDrawer.LOG) }

            QuickToolPill(
                label = "AUDIO",
                icon = Icons.Default.Mic,
                active = state.activeDrawer == ActiveDrawer.AUDIO,
                tag = "drawer_audio_button"
            ) { viewModel.toggleDrawer(ActiveDrawer.AUDIO) }
        } else {
            QuickToolPill(
                label = "PHOTO",
                icon = Icons.Outlined.CameraEnhance,
                active = state.activeDrawer == ActiveDrawer.PHOTO_PRO || state.photoConfig.use200MpMode,
                tag = "drawer_photo_button"
            ) { viewModel.toggleDrawer(ActiveDrawer.PHOTO_PRO) }
        }

        if (state.shootingMode == ShootingMode.CINEMATIC || state.shootingMode == ShootingMode.PORTRAIT) {
            QuickToolPill(
                label = state.blurConfig.aperturePreset.label,
                icon = Icons.Default.BlurOn,
                active = state.activeDrawer == ActiveDrawer.BOKEH || state.blurConfig.isEnabled,
                tag = "drawer_bokeh_button"
            ) { viewModel.toggleDrawer(ActiveDrawer.BOKEH) }
        }
    }
}

@Composable
private fun QuickToolPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (active) ElectricBlueContainer else HudGlass)
            .border(
                width = 1.dp,
                color = if (active) ElectricBlue else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) ElectricBlue else CinemaWhite,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CinemaWhite
        )
    }
}

@Composable
private fun LensSwitcherRow(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    val report = state.capabilityReport
    if (state.activeLensRole == CameraLensRole.FRONT) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(HudGlass)
                .border(1.dp, ElectricBlue.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = "FRONT · ${"%.1f".format(state.zoomRatio)}x",
                style = MaterialTheme.typography.labelSmall,
                color = CinemaWhite
            )
        }
        return
    }

    val hasUltraWide = report?.lensForRole(CameraLensRole.REAR_ULTRA_WIDE) != null
    val hasTele = report?.lensForRole(CameraLensRole.REAR_TELE) != null

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(HudGlass)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        if (hasUltraWide) {
            LensBubble(
                label = "0.6x",
                selected = state.activeLensRole == CameraLensRole.REAR_ULTRA_WIDE
            ) { viewModel.selectLens(CameraLensRole.REAR_ULTRA_WIDE) }
        }
        LensBubble(
            label = if (state.activeLensRole == CameraLensRole.REAR_MAIN && state.zoomRatio > 1.05f) {
                "${"%.1f".format(state.zoomRatio)}x"
            } else "1x",
            selected = state.activeLensRole == CameraLensRole.REAR_MAIN && state.zoomRatio < 1.9f
        ) {
            if (state.activeLensRole != CameraLensRole.REAR_MAIN) {
                viewModel.selectLens(CameraLensRole.REAR_MAIN)
            } else {
                viewModel.setZoomRatio(1.0f)
            }
        }
        LensBubble(
            label = "2x",
            selected = (hasTele && state.activeLensRole == CameraLensRole.REAR_TELE) ||
                (!hasTele && state.activeLensRole == CameraLensRole.REAR_MAIN && state.zoomRatio >= 1.9f)
        ) {
            if (hasTele) {
                viewModel.selectLens(CameraLensRole.REAR_TELE)
            } else {
                viewModel.setZoomRatio(2.0f)
            }
        }
    }
}

@Composable
private fun LensBubble(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (selected) ElectricBlue else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (selected) CinemaWhite else CinemaWhite.copy(alpha = 0.72f),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun ShootingModeSelector(
    activeMode: ShootingMode,
    onSelect: (ShootingMode) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        items(ShootingMode.entries) { mode ->
            val selected = mode == activeMode
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable { onSelect(mode) }
                    .padding(vertical = 4.dp, horizontal = 4.dp)
                    .testTag("mode_${mode.name.lowercase()}")
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) ElectricBlue else CinemaWhite.copy(alpha = 0.68f),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(width = if (selected) 18.dp else 0.dp, height = 2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ElectricBlue)
                )
            }
        }
    }
}

@Composable
private fun BottomShutterDeck(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        // Gallery Thumbnail Button
        val latest = state.galleryItems.firstOrNull()
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CinemaCharcoal)
                .border(1.5.dp, CinemaOutline, RoundedCornerShape(14.dp))
                .clickable(enabled = !state.isRecording) {
                    viewModel.navigateTo(AppScreen.GALLERY)
                }
                .testTag("gallery_thumbnail_button")
        ) {
            if (latest != null && !latest.isVideo) {
                Image(
                    painter = rememberAsyncImagePainter(latest.uri),
                    contentDescription = "Open Gallery",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = "Open Gallery",
                    tint = if (latest != null) ElectricBlue else CinemaTextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Precision Tactile Shutter / Record Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .border(
                    width = 3.5.dp,
                    color = when {
                        state.isRecording -> RecordCrimson
                        state.shootingMode == ShootingMode.CINEMATIC -> ElectricBlue
                        else -> CinemaWhite
                    },
                    shape = CircleShape
                )
                .clickable { viewModel.onShutterPressed() }
                .padding(6.dp)
                .testTag("shutter_record_button")
        ) {
            AnimatedContent(targetState = state.isRecording to state.shootingMode.isVideoMode, label = "shutter") { (recording, isVideo) ->
                when {
                    recording -> {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(RecordCrimson)
                        )
                    }
                    isVideo -> {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.shootingMode == ShootingMode.CINEMATIC) ElectricBlue else RecordCrimson
                                )
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(CinemaWhite)
                        )
                    }
                }
            }
        }

        // Switch Front / Rear Camera Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(HudGlass)
                .border(1.5.dp, CinemaOutline, CircleShape)
                .clickable(enabled = !state.isRecording) {
                    viewModel.flipFrontRearCamera()
                }
                .testTag("switch_camera_button")
        ) {
            Icon(
                imageVector = Icons.Default.Cameraswitch,
                contentDescription = "Switch Front or Rear Camera",
                tint = if (state.isRecording) CinemaTextSecondary else CinemaWhite,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

private fun formatTimecode(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
}
