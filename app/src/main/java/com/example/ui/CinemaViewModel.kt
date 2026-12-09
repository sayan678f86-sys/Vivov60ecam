package com.example.ui

import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Size
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioCaptureEngine
import com.example.audio.AudioConfig
import com.example.audio.AudioMeterState
import com.example.audio.AudioSourceOption
import com.example.camera.Camera2Controller
import com.example.camera.FlashMode
import com.example.camera.FocusPointUi
import com.example.camera.GridMode
import com.example.camera.LevelAndThermalMonitor
import com.example.camera.LevelState
import com.example.camera.LiveSensorTelemetry
import com.example.camera.ManualControlsState
import com.example.camera.ShootingMode
import com.example.camera.StorageInfo
import com.example.camera.ThermalLevel
import com.example.cinematic.BokehAperturePreset
import com.example.cinematic.BokehStyle
import com.example.cinematic.CinematicBlurConfig
import com.example.cinematic.SubjectSegmentationEngine
import com.example.devicecapabilities.CameraLensCapabilities
import com.example.devicecapabilities.CameraLensRole
import com.example.devicecapabilities.DeviceCapabilityReport
import com.example.devicecapabilities.DeviceCapabilityScanner
import com.example.filters.BuiltInCinemaPresets
import com.example.filters.CinemaGlRenderer
import com.example.filters.CinematicPreset
import com.example.filters.ColorGradingParams
import com.example.filters.LogProfileConfig
import com.example.filters.RenderPipelineState
import com.example.gallery.GalleryCategory
import com.example.gallery.GalleryRepository
import com.example.gallery.MediaItem
import com.example.photo.PhotoCaptureConfig
import com.example.photo.PhotoCaptureEngine
import com.example.photo.PhotoCaptureResult
import com.example.photo.PhotoTimerOption
import com.example.settings.CinemaSettings
import com.example.settings.PreviewQuality
import com.example.settings.SettingsRepository
import com.example.video.BitratePreset
import com.example.video.CinemaVideoRecorder
import com.example.video.RecordingState
import com.example.video.TimeLapseInterval
import com.example.video.VideoCodecType
import com.example.video.VideoFps
import com.example.video.VideoRecordingConfig
import com.example.video.VideoResolution
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppScreen {
    CAMERA,
    GALLERY,
    SETTINGS,
    CAPABILITY_REPORT
}

enum class ActiveDrawer {
    NONE,
    MANUAL,
    FILTERS,
    LOG,
    BOKEH,
    PHOTO_PRO,
    AUDIO,
    RESOLUTION_FPS
}

data class CinemaUiState(
    val currentScreen: AppScreen = AppScreen.CAMERA,
    val activeDrawer: ActiveDrawer = ActiveDrawer.NONE,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val capabilityReport: DeviceCapabilityReport? = null,
    val activeLensRole: CameraLensRole = CameraLensRole.REAR_MAIN,
    val shootingMode: ShootingMode = ShootingMode.VIDEO,
    val flashMode: FlashMode = FlashMode.OFF,
    val zoomRatio: Float = 1.0f,
    val manualControls: ManualControlsState = ManualControlsState(),
    val videoConfig: VideoRecordingConfig = VideoRecordingConfig(),
    val photoConfig: PhotoCaptureConfig = PhotoCaptureConfig(),
    val activePreset: CinematicPreset = BuiltInCinemaPresets.NONE,
    val colorGrading: ColorGradingParams = ColorGradingParams(),
    val logConfig: LogProfileConfig = LogProfileConfig(),
    val blurConfig: CinematicBlurConfig = CinematicBlurConfig(),
    val settings: CinemaSettings = CinemaSettings(),
    val recordingState: RecordingState = RecordingState.Idle,
    val sensorTelemetry: LiveSensorTelemetry = LiveSensorTelemetry(),
    val audioMeter: AudioMeterState = AudioMeterState(),
    val levelState: LevelState = LevelState(),
    val thermalLevel: ThermalLevel = ThermalLevel.NOMINAL,
    val batteryTempC: Float = 0f,
    val storageInfo: StorageInfo = StorageInfo(),
    val histogramBins: FloatArray = FloatArray(32),
    val focusPoint: FocusPointUi? = null,
    val countdownSecondsRemaining: Int = 0,
    val isCapturingPhoto: Boolean = false,
    val statusBanner: String? = null,
    val galleryItems: List<MediaItem> = emptyList(),
    val galleryCategory: GalleryCategory = GalleryCategory.ALL,
    val selectedGalleryItem: MediaItem? = null,
    val isBatteryOptimizationIgnored: Boolean = true
) {
    val activeLens: CameraLensCapabilities?
        get() = capabilityReport?.lensForRole(activeLensRole) ?: capabilityReport?.primaryRearLens

    val allPresets: List<CinematicPreset>
        get() = BuiltInCinemaPresets.ALL + settings.customPresets

    val isRecording: Boolean
        get() = recordingState is RecordingState.Recording || recordingState is RecordingState.Starting
}

class CinemaViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val scanner = DeviceCapabilityScanner(appContext)
    val settingsRepo = SettingsRepository(appContext)
    val galleryRepo = GalleryRepository(appContext)
    private val levelAndThermalMonitor = LevelAndThermalMonitor(appContext)
    private val audioEngine = AudioCaptureEngine(appContext)

    private val _uiState = MutableStateFlow(CinemaUiState())
    val uiState: StateFlow<CinemaUiState> = _uiState.asStateFlow()

    private val glRenderer = CinemaGlRenderer(
        onHistogramUpdated = { bins ->
            _uiState.update { it.copy(histogramBins = bins) }
        }
    )

    private val segmentationEngine = SubjectSegmentationEngine(
        onMaskReady = { bytes, w, h ->
            glRenderer.updateSegmentationMask(bytes, w, h)
        },
        onTelemetry = { tel ->
            _uiState.update {
                it.copy(
                    blurConfig = it.blurConfig.copy(
                        subjectDetected = tel.subjectDetected,
                        segmentationLatencyMs = tel.latencyMs,
                        performanceNotice = tel.performanceNotice
                    )
                )
            }
        }
    )

    private val cameraController = Camera2Controller(appContext, glRenderer, segmentationEngine)
    private val videoRecorder = CinemaVideoRecorder(appContext, glRenderer, audioEngine)
    private val photoEngine = PhotoCaptureEngine(appContext, segmentationEngine)

    private var bannerJob: Job? = null
    private var countdownJob: Job? = null
    private var isResumed = false
    private var isSurfaceAttached = false

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            // Gracefully stop recording if an incoming call takes audio focus
            if (_uiState.value.isRecording) {
                stopVideoRecording()
                showBanner("Recording saved safely due to incoming call / audio interruption")
            }
        }
    }

    init {
        // Perform complete hardware capability scan before opening any camera
        viewModelScope.launch {
            val report = scanner.scan()
            val savedSettings = settingsRepo.settingsFlow.first()
            _uiState.update {
                it.copy(
                    capabilityReport = report,
                    settings = savedSettings,
                    activeLensRole = savedSettings.defaultLensRole.takeIf { role ->
                        report.lensForRole(role) != null
                    } ?: CameraLensRole.REAR_MAIN,
                    videoConfig = it.videoConfig.copy(
                        resolution = savedSettings.defaultResolution,
                        fps = savedSettings.defaultFps,
                        bitratePreset = savedSettings.bitratePreset,
                        codec = savedSettings.videoCodec
                    ),
                    isBatteryOptimizationIgnored = levelAndThermalMonitor.isBatteryOptimizationIgnored()
                )
            }
            syncAudioConfig(savedSettings)
            refreshGallery()
            if (_uiState.value.hasCameraPermission && isResumed && _uiState.value.currentScreen == AppScreen.CAMERA) {
                reopenCameraSession()
            }
        }

        // Observe persistent settings changes
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                _uiState.update { it.copy(settings = s) }
                syncAudioConfig(s)
            }
        }

        // Observe engine flows
        viewModelScope.launch {
            cameraController.telemetry.collect { tel ->
                _uiState.update { it.copy(sensorTelemetry = tel) }
            }
        }
        viewModelScope.launch {
            videoRecorder.recordingState.collect { rec ->
                _uiState.update { it.copy(recordingState = rec) }
            }
        }
        viewModelScope.launch {
            audioEngine.meterState.collect { meter ->
                _uiState.update { it.copy(audioMeter = meter) }
            }
        }
        viewModelScope.launch {
            levelAndThermalMonitor.levelState.collect { lvl ->
                _uiState.update { it.copy(levelState = lvl) }
            }
        }
        viewModelScope.launch {
            levelAndThermalMonitor.thermalLevel.collect { therm ->
                _uiState.update { it.copy(thermalLevel = therm) }
            }
        }
        viewModelScope.launch {
            levelAndThermalMonitor.batteryTempC.collect { temp ->
                _uiState.update { it.copy(batteryTempC = temp) }
            }
        }
        viewModelScope.launch {
            levelAndThermalMonitor.storageInfo.collect { storage ->
                _uiState.update { it.copy(storageInfo = storage) }
            }
        }
    }

    fun onPermissionsUpdated(cameraGranted: Boolean, audioGranted: Boolean) {
        val prevCam = _uiState.value.hasCameraPermission
        _uiState.update {
            it.copy(hasCameraPermission = cameraGranted, hasAudioPermission = audioGranted)
        }
        if (cameraGranted && (!prevCam || !_uiState.value.sensorTelemetry.isCameraOpen) &&
            isResumed && _uiState.value.currentScreen == AppScreen.CAMERA
        ) {
            reopenCameraSession()
        }
        if (audioGranted && isResumed && _uiState.value.currentScreen == AppScreen.CAMERA) {
            audioEngine.startMonitoring()
        }
    }

    fun onAppResumed() {
        isResumed = true
        levelAndThermalMonitor.start()
        _uiState.update {
            it.copy(isBatteryOptimizationIgnored = levelAndThermalMonitor.isBatteryOptimizationIgnored())
        }
        if (_uiState.value.hasCameraPermission && _uiState.value.currentScreen == AppScreen.CAMERA) {
            reopenCameraSession()
        }
        if (_uiState.value.hasAudioPermission && _uiState.value.currentScreen == AppScreen.CAMERA) {
            audioEngine.startMonitoring()
        }
    }

    fun onAppPaused() {
        isResumed = false
        if (_uiState.value.isRecording) {
            stopVideoRecording()
        }
        audioEngine.stopMonitoring()
        cameraController.closeCamera()
        levelAndThermalMonitor.stop()
    }

    fun onPreviewSurfaceReady(surface: Surface, width: Int, height: Int) {
        isSurfaceAttached = true
        glRenderer.setPreviewSurface(surface, width, height)
        if (_uiState.value.hasCameraPermission && isResumed && !_uiState.value.sensorTelemetry.isCameraOpen) {
            reopenCameraSession()
        }
    }

    fun onPreviewSurfaceDestroyed() {
        isSurfaceAttached = false
        glRenderer.setPreviewSurface(null, 0, 0)
    }

    fun navigateTo(screen: AppScreen) {
        if (_uiState.value.isRecording && screen != AppScreen.CAMERA) {
            showBanner("Stop recording before leaving camera")
            return
        }
        _uiState.update {
            it.copy(
                currentScreen = screen,
                activeDrawer = ActiveDrawer.NONE,
                selectedGalleryItem = null
            )
        }
        when (screen) {
            AppScreen.CAMERA -> {
                if (_uiState.value.hasCameraPermission) reopenCameraSession()
                if (_uiState.value.hasAudioPermission) audioEngine.startMonitoring()
            }
            AppScreen.GALLERY -> {
                audioEngine.stopMonitoring()
                cameraController.closeCamera()
                refreshGallery()
            }
            AppScreen.SETTINGS, AppScreen.CAPABILITY_REPORT -> {
                audioEngine.stopMonitoring()
                cameraController.closeCamera()
                levelAndThermalMonitor.refreshStorage()
            }
        }
    }

    fun toggleDrawer(drawer: ActiveDrawer) {
        _uiState.update {
            it.copy(activeDrawer = if (it.activeDrawer == drawer) ActiveDrawer.NONE else drawer)
        }
    }

    fun selectShootingMode(mode: ShootingMode) {
        if (_uiState.value.isRecording) return
        vibrateTick()
        val prev = _uiState.value
        val nextVideoCfg = when (mode) {
            ShootingMode.SLOW_MOTION -> prev.videoConfig.copy(
                resolution = VideoResolution.FHD_1080P,
                fps = VideoFps.FPS_60,
                isSlowMotion = true,
                isTimeLapse = false,
                filenamePrefix = "V60_SLOMO"
            )
            ShootingMode.TIME_LAPSE -> prev.videoConfig.copy(
                isSlowMotion = false,
                isTimeLapse = true,
                filenamePrefix = "V60_TLAPSE"
            )
            ShootingMode.CINEMATIC -> prev.videoConfig.copy(
                isSlowMotion = false,
                isTimeLapse = false,
                filenamePrefix = "V60_CINE"
            )
            else -> prev.videoConfig.copy(
                isSlowMotion = false,
                isTimeLapse = false,
                filenamePrefix = "V60_VID"
            )
        }

        val nextDrawer = when (mode) {
            ShootingMode.PRO_VIDEO -> ActiveDrawer.MANUAL
            ShootingMode.CINEMATIC -> ActiveDrawer.BOKEH
            else -> ActiveDrawer.NONE
        }

        _uiState.update {
            it.copy(
                shootingMode = mode,
                videoConfig = nextVideoCfg,
                activeDrawer = nextDrawer
            )
        }
        syncGlPipelineState()
        reopenCameraSession()
    }

    fun selectLens(role: CameraLensRole) {
        if (_uiState.value.isRecording) return
        val report = _uiState.value.capabilityReport ?: return
        if (report.lensForRole(role) == null) {
            showBanner("${role.label} not available on this device")
            return
        }
        vibrateTick()
        _uiState.update {
            it.copy(
                activeLensRole = role,
                zoomRatio = 1.0f,
                manualControls = it.manualControls.copy(aeLocked = false, afLocked = false)
            )
        }
        syncGlPipelineState()
        reopenCameraSession()
    }

    fun flipFrontRearCamera() {
        val current = _uiState.value.activeLensRole
        val next = if (current == CameraLensRole.FRONT) {
            CameraLensRole.REAR_MAIN
        } else {
            CameraLensRole.FRONT
        }
        selectLens(next)
    }

    fun cycleFlashMode() {
        val lens = _uiState.value.activeLens
        if (lens?.supportsFlash != true) {
            showBanner("Flash unavailable on ${lens?.role?.label ?: "this camera"}")
            return
        }
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        _uiState.update { it.copy(flashMode = next) }
        cameraController.setFlashMode(next)
    }

    fun toggleHdr() {
        _uiState.update {
            it.copy(photoConfig = it.photoConfig.copy(hdrEnabled = !it.photoConfig.hdrEnabled))
        }
        reopenCameraSession()
    }

    fun cycleGridMode() {
        val modes = GridMode.entries
        val currentIdx = modes.indexOf(_uiState.value.settings.gridMode)
        val next = modes[(currentIdx + 1) % modes.size]
        viewModelScope.launch { settingsRepo.updateGridMode(next) }
    }

    fun setZoomRatio(zoom: Float) {
        val range = _uiState.value.activeLens?.zoomRange ?: 1f..4f
        val clamped = zoom.coerceIn(range.start, range.endInclusive)
        _uiState.update { it.copy(zoomRatio = clamped) }
        cameraController.setZoomRatio(clamped)
    }

    fun tapToFocus(normX: Float, normY: Float) {
        _uiState.update {
            it.copy(
                focusPoint = FocusPointUi(normX, normY, isLocked = it.manualControls.afLocked)
            )
        }
        cameraController.triggerTapToFocus(normX, normY)
    }

    fun adjustTouchExposure(deltaEvSteps: Int) {
        val range = _uiState.value.activeLens?.exposureCompRange ?: return
        val next = (_uiState.value.manualControls.exposureCompIndex + deltaEvSteps)
            .coerceIn(range.lower, range.upper)
        updateManualControls { it.copy(isoAuto = true, shutterAuto = true, exposureCompIndex = next) }
    }

    fun updateManualControls(transform: (ManualControlsState) -> ManualControlsState) {
        val updated = transform(_uiState.value.manualControls)
        _uiState.update { it.copy(manualControls = updated) }
        cameraController.updateManualControls(updated)
        syncGlPipelineState()
    }

    fun updateVideoResolution(resolution: VideoResolution) {
        if (_uiState.value.isRecording) return
        val candidate = _uiState.value.videoConfig.copy(resolution = resolution)
        val validated = videoRecorder.validateConfig(candidate, _uiState.value.capabilityReport)
        validated.adjustmentNotice?.let { showBanner(it) }
        val finalRes = VideoResolution.entries.firstOrNull {
            it.width == validated.width && it.height == validated.height
        } ?: resolution
        val finalFps = VideoFps.entries.firstOrNull { it.fps == validated.fps } ?: candidate.fps
        _uiState.update {
            it.copy(
                videoConfig = it.videoConfig.copy(
                    resolution = finalRes,
                    fps = finalFps,
                    codec = validated.codec
                )
            )
        }
        reopenCameraSession()
    }

    fun updateVideoFps(fps: VideoFps) {
        if (_uiState.value.isRecording) return
        val candidate = _uiState.value.videoConfig.copy(fps = fps)
        val validated = videoRecorder.validateConfig(candidate, _uiState.value.capabilityReport)
        validated.adjustmentNotice?.let { showBanner(it) }
        val finalFps = VideoFps.entries.firstOrNull { it.fps == validated.fps } ?: fps
        _uiState.update {
            it.copy(videoConfig = it.videoConfig.copy(fps = finalFps))
        }
        reopenCameraSession()
    }

    fun updateBitratePreset(preset: BitratePreset) {
        if (_uiState.value.isRecording) return
        _uiState.update {
            it.copy(videoConfig = it.videoConfig.copy(bitratePreset = preset))
        }
        viewModelScope.launch { settingsRepo.updateBitratePreset(preset) }
    }

    fun updateVideoCodec(codec: VideoCodecType) {
        if (_uiState.value.isRecording) return
        if (codec == VideoCodecType.H265 && _uiState.value.capabilityReport?.h265Encoder == null) {
            showBanner("H.265 hardware encoder not supported on this device")
            return
        }
        _uiState.update {
            it.copy(videoConfig = it.videoConfig.copy(codec = codec))
        }
        viewModelScope.launch { settingsRepo.updateVideoCodec(codec) }
    }

    fun updateTimeLapseInterval(interval: TimeLapseInterval) {
        _uiState.update {
            it.copy(videoConfig = it.videoConfig.copy(timeLapseInterval = interval))
        }
    }

    fun selectPreset(preset: CinematicPreset) {
        _uiState.update {
            it.copy(
                activePreset = preset,
                colorGrading = ColorGradingParams(intensity = 1.0f)
            )
        }
        syncGlPipelineState()
    }

    fun updateColorGrading(transform: (ColorGradingParams) -> ColorGradingParams) {
        _uiState.update { it.copy(colorGrading = transform(it.colorGrading)) }
        syncGlPipelineState()
    }

    fun saveCurrentAsCustomPreset(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val cur = _uiState.value
        val base = cur.activePreset
        val g = cur.colorGrading
        val custom = CinematicPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = clean,
            shortName = clean.take(10),
            description = "Custom cinema grade based on ${base.name}",
            shadowTintR = base.shadowTintR,
            shadowTintG = base.shadowTintG,
            shadowTintB = base.shadowTintB,
            highlightTintR = base.highlightTintR,
            highlightTintG = base.highlightTintG,
            highlightTintB = base.highlightTintB,
            baseContrast = (base.baseContrast + g.contrast).coerceIn(-0.5f, 0.5f),
            baseSaturation = (base.baseSaturation + g.saturation).coerceIn(-1f, 1f),
            baseTemperature = (base.baseTemperature + g.temperature).coerceIn(-1f, 1f),
            baseTint = (base.baseTint + g.tint).coerceIn(-1f, 1f),
            baseHighlights = (base.baseHighlights + g.highlights).coerceIn(-0.5f, 0.5f),
            baseShadows = (base.baseShadows + g.shadows).coerceIn(-0.5f, 0.5f),
            baseFade = (base.baseFade + g.fade).coerceIn(0f, 0.35f),
            baseSharpness = (base.baseSharpness + g.sharpness).coerceIn(0f, 1f),
            monochrome = base.monochrome,
            isCustom = true
        )
        viewModelScope.launch {
            settingsRepo.saveCustomPreset(custom)
            selectPreset(custom)
            showBanner("Saved custom preset \"$clean\"")
        }
    }

    fun deleteCustomPreset(presetId: String) {
        viewModelScope.launch {
            settingsRepo.deleteCustomPreset(presetId)
            if (_uiState.value.activePreset.id == presetId) {
                selectPreset(BuiltInCinemaPresets.NONE)
            }
        }
    }

    fun toggleLogProfile(enabled: Boolean) {
        val lens = _uiState.value.activeLens
        _uiState.update {
            it.copy(
                logConfig = it.logConfig.copy(
                    isLogEnabled = enabled,
                    isNativeSensorLog = lens?.supportsNativeLogProfile == true
                )
            )
        }
        syncGlPipelineState()
        if (enabled) {
            showBanner("Flat / Log-Style recording profile enabled — Monitoring LUT keeps preview natural")
        }
    }

    fun toggleLogMonitoringLut(enabled: Boolean) {
        _uiState.update {
            it.copy(logConfig = it.logConfig.copy(isMonitoringLutEnabled = enabled))
        }
        syncGlPipelineState()
    }

    fun updateBlurConfig(transform: (CinematicBlurConfig) -> CinematicBlurConfig) {
        _uiState.update { it.copy(blurConfig = transform(it.blurConfig)) }
        syncGlPipelineState()
    }

    fun updatePhotoConfig(transform: (PhotoCaptureConfig) -> PhotoCaptureConfig) {
        val prev = _uiState.value.photoConfig
        val next = transform(prev)
        _uiState.update { it.copy(photoConfig = next) }
        if (prev.use200MpMode != next.use200MpMode || prev.nightModeEnabled != next.nightModeEnabled || prev.hdrEnabled != next.hdrEnabled) {
            reopenCameraSession()
        }
    }

    fun applyThermalDowngrade() {
        if (_uiState.value.isRecording) {
            stopVideoRecording()
        }
        _uiState.update {
            it.copy(
                videoConfig = it.videoConfig.copy(
                    resolution = VideoResolution.FHD_1080P,
                    fps = VideoFps.FPS_30,
                    bitratePreset = BitratePreset.STANDARD
                )
            )
        }
        reopenCameraSession()
        showBanner("Thermal protection: switched to 1080p 30 FPS (12 Mbps)")
    }

    fun onShutterPressed() {
        val state = _uiState.value
        if (!state.hasCameraPermission) return

        if (state.shootingMode.isVideoMode) {
            if (state.isRecording) {
                stopVideoRecording()
            } else {
                startVideoRecording()
            }
        } else {
            val timerSec = state.photoConfig.timer.seconds
            if (timerSec > 0 && state.countdownSecondsRemaining == 0) {
                startPhotoCountdown(timerSec)
            } else if (state.countdownSecondsRemaining > 0) {
                countdownJob?.cancel()
                _uiState.update { it.copy(countdownSecondsRemaining = 0) }
            } else {
                capturePhotoNow()
            }
        }
    }

    private fun startPhotoCountdown(seconds: Int) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (s in seconds downTo 1) {
                _uiState.update { it.copy(countdownSecondsRemaining = s) }
                vibrateTick()
                delay(1000L)
            }
            _uiState.update { it.copy(countdownSecondsRemaining = 0) }
            capturePhotoNow()
        }
    }

    private fun capturePhotoNow() {
        val state = _uiState.value
        if (state.isCapturingPhoto) return
        vibrateShutter()
        _uiState.update { it.copy(isCapturingPhoto = true) }

        val prefix = when {
            state.shootingMode == ShootingMode.PORTRAIT -> "V60_PORTRAIT"
            state.photoConfig.use200MpMode && state.activeLens?.supports200Mp == true -> "V60_200MP"
            state.activePreset.id != BuiltInCinemaPresets.NONE.id -> "V60_FLT_IMG"
            else -> "V60_IMG"
        }
        val burstCount = if (state.photoConfig.burstEnabled) 4 else 1
        val applyBokeh = state.shootingMode == ShootingMode.PORTRAIT && state.blurConfig.isEnabled
        val isFront = state.activeLensRole == CameraLensRole.FRONT

        cameraController.captureStillPhoto(burstCount = burstCount) { jpegBytes ->
            viewModelScope.launch {
                val result = photoEngine.saveJpegBytes(
                    jpegBytes = jpegBytes,
                    prefix = prefix,
                    applyPortraitBokeh = applyBokeh,
                    bokehStrength = state.blurConfig.effectiveBlurAmount,
                    mirrorFront = isFront
                )
                _uiState.update { it.copy(isCapturingPhoto = false) }
                when (result) {
                    is PhotoCaptureResult.Success -> {
                        showBanner("Saved ${result.displayName} (${result.width}×${result.height})")
                        levelAndThermalMonitor.refreshStorage()
                        refreshGallery()
                    }
                    is PhotoCaptureResult.Error -> showBanner("Photo error: ${result.message}")
                }
            }
        }
    }

    private fun startVideoRecording() {
        val state = _uiState.value
        if (state.storageInfo.availableBytes in 1L..(150L * 1024L * 1024L)) {
            showBanner("Low storage (<150 MB remaining). Free space before recording.")
            return
        }
        vibrateShutter()
        requestAudioFocus()

        val prefix = when {
            state.logConfig.isLogEnabled -> "V60_LOG"
            state.shootingMode == ShootingMode.CINEMATIC -> "V60_CINE"
            state.shootingMode == ShootingMode.SLOW_MOTION -> "V60_SLOMO"
            state.shootingMode == ShootingMode.TIME_LAPSE -> "V60_TLAPSE"
            state.activePreset.id != BuiltInCinemaPresets.NONE.id -> "V60_FLT"
            else -> "V60_VID"
        }

        val config = state.videoConfig.copy(filenamePrefix = prefix)
        val orientationHint = if (state.activeLensRole == CameraLensRole.FRONT) 270 else 90
        val started = videoRecorder.startRecording(
            config = config,
            report = state.capabilityReport,
            orientationHintDegrees = orientationHint,
            recordAudio = state.hasAudioPermission,
            onAdjusted = { notice -> showBanner(notice) }
        )
        if (!started) {
            abandonAudioFocus()
            showBanner("Unable to start video encoder for selected configuration")
        }
    }

    fun stopVideoRecording() {
        vibrateTick()
        viewModelScope.launch {
            val savedUri = videoRecorder.stopRecording()
            abandonAudioFocus()
            if (_uiState.value.hasAudioPermission && _uiState.value.currentScreen == AppScreen.CAMERA) {
                audioEngine.startMonitoring()
            }
            levelAndThermalMonitor.refreshStorage()
            if (savedUri != null) {
                showBanner("Video saved to Movies/V60CINEMAPRO")
                refreshGallery()
            }
        }
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val items = galleryRepo.loadMediaItems()
            _uiState.update { it.copy(galleryItems = items) }
        }
    }

    fun selectGalleryCategory(category: GalleryCategory) {
        _uiState.update { it.copy(galleryCategory = category) }
    }

    fun openGalleryItem(item: MediaItem?) {
        _uiState.update { it.copy(selectedGalleryItem = item) }
        if (item != null && item.isVideo) {
            viewModelScope.launch {
                val enriched = galleryRepo.enrichVideoMetadata(item)
                _uiState.update { state ->
                    if (state.selectedGalleryItem?.id == item.id) {
                        state.copy(selectedGalleryItem = enriched)
                    } else state
                }
            }
        }
    }

    fun deleteGalleryItem(item: MediaItem) {
        viewModelScope.launch {
            val deleted = galleryRepo.deleteItem(item)
            if (deleted) {
                _uiState.update { it.copy(selectedGalleryItem = null) }
                refreshGallery()
                levelAndThermalMonitor.refreshStorage()
                showBanner("Deleted ${item.displayName}")
            }
        }
    }

    fun renameGalleryItem(item: MediaItem, newName: String) {
        viewModelScope.launch {
            val ok = galleryRepo.renameItem(item, newName)
            if (ok) {
                refreshGallery()
                showBanner("Renamed to $newName")
                _uiState.update { it.copy(selectedGalleryItem = null) }
            }
        }
    }

    fun updateAudioSource(source: AudioSourceOption) {
        viewModelScope.launch { settingsRepo.updateAudioSource(source) }
    }

    fun updateStereoAudio(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateStereoAudio(enabled) }
    }

    fun updateWindReduction(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateWindReduction(enabled) }
    }

    fun updateAudioBitrate(kbps: Int) {
        viewModelScope.launch { settingsRepo.updateAudioBitrate(kbps) }
    }

    fun updatePreviewQuality(quality: PreviewQuality) {
        viewModelScope.launch { settingsRepo.updatePreviewQuality(quality) }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsRepo.resetToDefaults()
            _uiState.update {
                it.copy(
                    activePreset = BuiltInCinemaPresets.NONE,
                    colorGrading = ColorGradingParams(),
                    logConfig = LogProfileConfig(),
                    manualControls = ManualControlsState(),
                    blurConfig = CinematicBlurConfig(),
                    videoConfig = VideoRecordingConfig()
                )
            }
            syncGlPipelineState()
            showBanner("Settings reset to factory defaults")
        }
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(3600L)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    private fun syncAudioConfig(s: CinemaSettings) {
        audioEngine.updateConfig(
            AudioConfig(
                sourceOption = s.audioSource,
                stereoEnabled = s.stereoAudio,
                windNoiseReduction = s.windNoiseReduction,
                bitrateBps = s.audioBitrateKbps * 1000
            )
        )
    }

    private fun syncGlPipelineState() {
        val s = _uiState.value
        val bokehActive = s.shootingMode == ShootingMode.CINEMATIC || s.shootingMode == ShootingMode.PORTRAIT
        glRenderer.updatePipelineState(
            RenderPipelineState(
                preset = s.activePreset,
                grading = s.colorGrading,
                logConfig = s.logConfig,
                blurConfig = s.blurConfig,
                bokehModeActive = bokehActive,
                zebraEnabled = s.manualControls.showZebra,
                peakingEnabled = s.manualControls.showFocusPeaking,
                histogramEnabled = s.manualControls.showHistogram,
                mirrorFrontCamera = s.activeLensRole == CameraLensRole.FRONT
            )
        )
    }

    private fun reopenCameraSession() {
        val s = _uiState.value
        if (!s.hasCameraPermission) return
        val lens = s.activeLens ?: return
        val enableSeg = s.shootingMode == ShootingMode.CINEMATIC || s.shootingMode == ShootingMode.PORTRAIT
        val streamTarget = if (s.shootingMode.isVideoMode) {
            Size(s.videoConfig.resolution.width, s.videoConfig.resolution.height)
        } else {
            Size(1920, 1080)
        }
        syncGlPipelineState()
        cameraController.openCamera(
            lens = lens,
            targetVideoSize = streamTarget,
            targetFps = s.videoConfig.fps.fps,
            enableSegmentationStream = enableSeg,
            use200MpStill = s.photoConfig.use200MpMode && s.shootingMode == ShootingMode.PHOTO,
            isVideoMode = s.shootingMode.isVideoMode,
            stabilizationEnabled = s.settings.enableOisEis,
            hdrEnabled = s.photoConfig.hdrEnabled,
            nightEnabled = s.photoConfig.nightModeEnabled
        )
        cameraController.updateManualControls(s.manualControls)
        cameraController.setFlashMode(s.flashMode)
        cameraController.setZoomRatio(s.zoomRatio)
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        }
    }

    private fun vibrateTick() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(14L, 80))
            }
        }
    }

    private fun vibrateShutter() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(28L, 160))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (_uiState.value.isRecording) {
            videoRecorder.stopRecording()
        }
        audioEngine.stopMonitoring()
        levelAndThermalMonitor.stop()
        cameraController.release()
        segmentationEngine.close()
        glRenderer.release()
    }
}
