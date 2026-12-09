package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import com.example.cinematic.SubjectSegmentationEngine
import com.example.devicecapabilities.CameraLensCapabilities
import com.example.filters.CinemaGlRenderer
import com.example.filters.ColorMath
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LiveSensorTelemetry(
    val activeIso: Int = 100,
    val activeShutterNs: Long = 16_666_666L,
    val afState: Int = CaptureResult.CONTROL_AF_STATE_INACTIVE,
    val aeState: Int = CaptureResult.CONTROL_AE_STATE_INACTIVE,
    val isCameraOpen: Boolean = false,
    val errorMessage: String? = null
) {
    val formattedLiveShutter: String
        get() {
            if (activeShutterNs <= 0L) return "--"
            val denom = (1_000_000_000.0 / activeShutterNs).roundToInt().coerceAtLeast(1)
            return if (denom >= 2) "1/$denom" else "${"%.1f".format(activeShutterNs / 1e9)}s"
        }
}

/**
 * Production Android Camera2 hardware controller.
 * Manages thread-safe camera open/close/lens switching, real manual ISO/Shutter/WB/Focus,
 * tap-to-focus/meter, pinch-to-zoom, OIS/EIS, high-resolution JPEG/200MP still capture,
 * and decoupled segmentation YUV streaming for AI portrait video bokeh.
 */
class Camera2Controller(
    private val context: Context,
    private val glRenderer: CinemaGlRenderer,
    private val segmentationEngine: SubjectSegmentationEngine
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val cameraThread = HandlerThread("V60Camera2Thread").apply { start() }
    private val cameraHandler = Handler(cameraThread.looper)
    private val sessionExecutor = Executors.newSingleThreadExecutor()
    private val openCloseLock = Semaphore(1)

    private val _telemetry = MutableStateFlow(LiveSensorTelemetry())
    val telemetry: StateFlow<LiveSensorTelemetry> = _telemetry.asStateFlow()

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null

    private var jpegImageReader: ImageReader? = null
    private var segmentationImageReader: ImageReader? = null
    private var activeLens: CameraLensCapabilities? = null
    private var activeCharacteristics: CameraCharacteristics? = null

    @Volatile
    private var currentManualControls = ManualControlsState()
    @Volatile
    private var currentFlashMode = FlashMode.OFF
    @Volatile
    private var currentZoomRatio = 1.0f
    @Volatile
    private var currentTargetFps = 30
    @Volatile
    private var currentStabilization = true
    @Volatile
    private var currentHdr = false
    @Volatile
    private var currentNight = false
    @Volatile
    private var currentIsVideoMode = false
    @Volatile
    private var currentHighDemandBokeh = false

    @Volatile
    private var pendingPhotoCallback: ((ByteArray) -> Unit)? = null

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        private var lastUpdateMs = 0L
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val now = System.currentTimeMillis()
            if (now - lastUpdateMs < 180L) return
            lastUpdateMs = now
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: _telemetry.value.activeIso
            val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: _telemetry.value.activeShutterNs
            val af = result.get(CaptureResult.CONTROL_AF_STATE) ?: CaptureResult.CONTROL_AF_STATE_INACTIVE
            val ae = result.get(CaptureResult.CONTROL_AE_STATE) ?: CaptureResult.CONTROL_AE_STATE_INACTIVE
            _telemetry.value = _telemetry.value.copy(
                activeIso = iso,
                activeShutterNs = exp,
                afState = af,
                aeState = ae
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun openCamera(
        lens: CameraLensCapabilities,
        targetVideoSize: Size,
        targetFps: Int,
        enableSegmentationStream: Boolean,
        use200MpStill: Boolean,
        isVideoMode: Boolean,
        stabilizationEnabled: Boolean,
        hdrEnabled: Boolean,
        nightEnabled: Boolean
    ) {
        cameraHandler.post {
            closeCameraInternal()
            activeLens = lens
            currentTargetFps = targetFps
            currentIsVideoMode = isVideoMode
            currentStabilization = stabilizationEnabled
            currentHdr = hdrEnabled
            currentNight = nightEnabled
            currentHighDemandBokeh = targetVideoSize.width >= 2560 || targetFps >= 60

            val chars = runCatching { cameraManager.getCameraCharacteristics(lens.cameraId) }.getOrNull()
            if (chars == null) {
                _telemetry.value = _telemetry.value.copy(
                    isCameraOpen = false,
                    errorMessage = "Camera ${lens.cameraId} characteristics unavailable"
                )
                return@post
            }
            activeCharacteristics = chars

            // Pick closest supported Camera2 stream size for OpenGL SurfaceTexture
            val streamSize = chooseOptimalStreamSize(lens.supportedVideoSizes, targetVideoSize)
            val glSurface = glRenderer.initialize(
                bufferWidth = streamSize.width,
                bufferHeight = streamSize.height,
                sensorOrientation = lens.sensorOrientation
            )
            if (glSurface == null) {
                _telemetry.value = _telemetry.value.copy(
                    isCameraOpen = false,
                    errorMessage = "OpenGL preview surface failed to initialize"
                )
                return@post
            }

            // Prepare high-res JPEG ImageReader
            val stillSize = if (use200MpStill && lens.maxHighResPhotoSize != null) {
                lens.maxHighResPhotoSize
            } else {
                lens.maxPhotoSize
            }
            jpegImageReader = ImageReader.newInstance(
                stillSize.width,
                stillSize.height,
                ImageFormat.JPEG,
                2
            ).apply {
                setOnImageAvailableListener({ reader ->
                    val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val buf = image.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        pendingPhotoCallback?.invoke(bytes)
                    } finally {
                        image.close()
                    }
                }, cameraHandler)
            }

            // Prepare decoupled low-res YUV ImageReader for real-time AI Selfie Segmentation
            if (enableSegmentationStream) {
                segmentationImageReader = ImageReader.newInstance(
                    480,
                    360,
                    ImageFormat.YUV_420_888,
                    2
                ).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        segmentationEngine.processCameraImage(
                            image = img,
                            rotationDegrees = lens.sensorOrientation,
                            highDemandMode = currentHighDemandBokeh
                        )
                    }, cameraHandler)
                }
            }

            try {
                if (!openCloseLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
                    Log.w(TAG, "Timed out waiting for camera open lock")
                    return@post
                }
                cameraManager.openCamera(
                    lens.cameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(device: CameraDevice) {
                            openCloseLock.release()
                            cameraDevice = device
                            _telemetry.value = _telemetry.value.copy(
                                isCameraOpen = true,
                                errorMessage = null
                            )
                            createCaptureSession(device, glSurface)
                        }

                        override fun onDisconnected(device: CameraDevice) {
                            openCloseLock.release()
                            device.close()
                            cameraDevice = null
                            _telemetry.value = _telemetry.value.copy(
                                isCameraOpen = false,
                                errorMessage = "Camera disconnected by system"
                            )
                        }

                        override fun onError(device: CameraDevice, error: Int) {
                            openCloseLock.release()
                            device.close()
                            cameraDevice = null
                            _telemetry.value = _telemetry.value.copy(
                                isCameraOpen = false,
                                errorMessage = "Camera2 hardware error ($error)"
                            )
                        }
                    },
                    cameraHandler
                )
            } catch (e: SecurityException) {
                openCloseLock.release()
                _telemetry.value = _telemetry.value.copy(
                    isCameraOpen = false,
                    errorMessage = "Camera permission required"
                )
            } catch (t: Throwable) {
                openCloseLock.release()
                Log.e(TAG, "openCamera failed", t)
                _telemetry.value = _telemetry.value.copy(
                    isCameraOpen = false,
                    errorMessage = t.message ?: "Unable to open camera"
                )
            }
        }
    }

    private fun createCaptureSession(
        device: CameraDevice,
        glSurface: Surface,
        allowFallback: Boolean = true
    ) {
        val surfaces = mutableListOf(glSurface)
        if (allowFallback) {
            jpegImageReader?.surface?.let { surfaces += it }
            segmentationImageReader?.surface?.let { surfaces += it }
        } else {
            jpegImageReader?.surface?.let { surfaces += it }
        }

        val template = if (currentIsVideoMode && allowFallback) {
            CameraDevice.TEMPLATE_RECORD
        } else {
            CameraDevice.TEMPLATE_PREVIEW
        }

        val builder = try {
            device.createCaptureRequest(template).apply {
                addTarget(glSurface)
                if (allowFallback) {
                    segmentationImageReader?.surface?.let { addTarget(it) }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create capture request builder", t)
            return
        }
        previewRequestBuilder = builder

        val stateCallback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice == null) return
                captureSession = session
                _telemetry.value = _telemetry.value.copy(errorMessage = null)
                applyAllParametersToBuilder(builder)
                updateRepeatingRequest()
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                Log.w(TAG, "CaptureSession configuration failed (allowFallback=$allowFallback)")
                if (allowFallback) {
                    // Retry with streamlined preview+photo session (without extra YUV stream)
                    createCaptureSession(device, glSurface, allowFallback = false)
                } else {
                    _telemetry.value = _telemetry.value.copy(
                        errorMessage = "Camera stream configuration failed on this sensor"
                    )
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val outputConfigs = surfaces.map { OutputConfiguration(it) }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    outputConfigs,
                    sessionExecutor,
                    stateCallback
                )
                device.createCaptureSession(sessionConfig)
            } else {
                @Suppress("DEPRECATION")
                device.createCaptureSession(surfaces, stateCallback, cameraHandler)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "createCaptureSession failed", t)
        }
    }

    fun updateManualControls(state: ManualControlsState) {
        currentManualControls = state
        cameraHandler.post {
            val builder = previewRequestBuilder ?: return@post
            applyAllParametersToBuilder(builder)
            updateRepeatingRequest()
        }
    }

    fun setFlashMode(mode: FlashMode) {
        currentFlashMode = mode
        cameraHandler.post {
            val builder = previewRequestBuilder ?: return@post
            applyAllParametersToBuilder(builder)
            updateRepeatingRequest()
        }
    }

    fun setZoomRatio(zoomRatio: Float) {
        val range = activeLens?.zoomRange ?: 1f..4f
        currentZoomRatio = zoomRatio.coerceIn(range.start, range.endInclusive)
        cameraHandler.post {
            val builder = previewRequestBuilder ?: return@post
            applyZoom(builder, currentZoomRatio)
            updateRepeatingRequest()
        }
    }

    fun triggerTapToFocus(normX: Float, normY: Float) {
        cameraHandler.post {
            val session = captureSession ?: return@post
            val builder = previewRequestBuilder ?: return@post
            val chars = activeCharacteristics ?: return@post
            val sensorRect = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@post

            // Convert portrait screen normalized coordinates to sensor coordinates
            val sensorX = (normY.coerceIn(0.05f, 0.95f) * sensorRect.width()).toInt()
            val sensorY = ((1f - normX.coerceIn(0.05f, 0.95f)) * sensorRect.height()).toInt()
            val halfW = (sensorRect.width() * 0.08f).toInt().coerceAtLeast(60)
            val halfH = (sensorRect.height() * 0.08f).toInt().coerceAtLeast(60)

            val meteringRect = MeteringRectangle(
                (sensorX - halfW).coerceIn(0, sensorRect.width() - 1),
                (sensorY - halfH).coerceIn(0, sensorRect.height() - 1),
                (halfW * 2).coerceAtMost(sensorRect.width()),
                (halfH * 2).coerceAtMost(sensorRect.height()),
                MeteringRectangle.METERING_WEIGHT_MAX - 1
            )

            val maxAf = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0
            val maxAe = chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0

            if (maxAf > 0 && currentManualControls.focusAuto) {
                builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(meteringRect))
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
            }
            if (maxAe > 0 && currentManualControls.isoAuto && currentManualControls.shutterAuto) {
                builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(meteringRect))
                builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_START)
            }

            runCatching { session.capture(builder.build(), captureCallback, cameraHandler) }

            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
            builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
            updateRepeatingRequest()
        }
    }

    fun captureStillPhoto(
        burstCount: Int = 1,
        onJpegCaptured: (ByteArray) -> Unit
    ) {
        cameraHandler.post {
            val device = cameraDevice ?: return@post
            val session = captureSession ?: return@post
            val readerSurface = jpegImageReader?.surface ?: return@post
            val lens = activeLens ?: return@post

            pendingPhotoCallback = onJpegCaptured

            try {
                val stillBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(readerSurface)
                    applyAllParametersToBuilder(this)
                    set(CaptureRequest.JPEG_QUALITY, 96.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, lens.sensorOrientation)
                }

                if (burstCount > 1) {
                    val requests = List(burstCount.coerceAtMost(6)) { stillBuilder.build() }
                    session.captureBurst(requests, captureCallback, cameraHandler)
                } else {
                    session.capture(stillBuilder.build(), captureCallback, cameraHandler)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Still capture failed", t)
            }
        }
    }

    private fun applyAllParametersToBuilder(builder: CaptureRequest.Builder) {
        val lens = activeLens ?: return
        val manual = currentManualControls

        // 1. Target FPS range
        val chosenFpsRange = chooseBestFpsRange(lens.supportedFpsRanges, currentTargetFps)
        if (chosenFpsRange != null) {
            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosenFpsRange)
        }

        // 2. Exposure / ISO / Shutter Speed
        val manualExposureActive = (!manual.isoAuto || !manual.shutterAuto) && lens.supportsManualSensor
        if (manualExposureActive) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoRange = lens.isoRange
            val targetIso = if (isoRange != null) {
                manual.isoValue.coerceIn(isoRange.lower, isoRange.upper)
            } else manual.isoValue
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, targetIso)

            val expRange = lens.exposureTimeRangeNs
            val targetExp = if (expRange != null) {
                manual.shutterSpeedNs.coerceIn(expRange.lower, expRange.upper)
            } else manual.shutterSpeedNs
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, targetExp)
        } else {
            val aeMode = when {
                !lens.supportsFlash || currentFlashMode == FlashMode.OFF || currentFlashMode == FlashMode.TORCH ->
                    CaptureRequest.CONTROL_AE_MODE_ON
                currentFlashMode == FlashMode.ON ->
                    CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                else ->
                    CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
            }
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            lens.exposureCompRange?.let { compRange ->
                builder.set(
                    CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                    manual.exposureCompIndex.coerceIn(compRange.lower, compRange.upper)
                )
            }
            builder.set(CaptureRequest.CONTROL_AE_LOCK, manual.aeLocked)
        }

        // 3. Flash Torch
        if (lens.supportsFlash) {
            val flashMode = when {
                currentFlashMode == FlashMode.TORCH -> CaptureRequest.FLASH_MODE_TORCH
                currentFlashMode == FlashMode.ON && currentIsVideoMode -> CaptureRequest.FLASH_MODE_TORCH
                else -> CaptureRequest.FLASH_MODE_OFF
            }
            builder.set(CaptureRequest.FLASH_MODE, flashMode)
        }

        // 4. White Balance (Auto or Manual Kelvin RGGB)
        if (!manual.whiteBalanceAuto && lens.supportsManualPostProcessing) {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(
                CaptureRequest.COLOR_CORRECTION_MODE,
                CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
            )
            builder.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, ColorMath.identityColorTransform)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, ColorMath.kelvinToRggb(manual.kelvin))
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
        }

        // 5. Focus (Auto / Manual Diopter / AF Lock)
        if (!manual.focusAuto && lens.supportsManualFocus) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            val diopter = (manual.focusDistanceNormalized.coerceIn(0f, 1f) * lens.minFocusDistance)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter)
        } else if (manual.afLocked) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
        } else {
            val afMode = if (currentIsVideoMode) {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            } else {
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            }
            builder.set(CaptureRequest.CONTROL_AF_MODE, afMode)
        }

        // 6. Optical & Electronic Stabilization
        if (lens.supportsOis) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (currentStabilization) {
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                } else {
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                }
            )
        }
        if (lens.supportsEis) {
            val eisVal = if (currentStabilization && currentIsVideoMode) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                } else {
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                }
            } else {
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            }
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, eisVal)
        }

        // 7. Scene mode (HDR / Night when exposed by Camera2)
        val availScenes = activeCharacteristics?.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)
            ?.toSet().orEmpty()
        when {
            currentNight && CameraMetadata.CONTROL_SCENE_MODE_NIGHT in availScenes -> {
                builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
                builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_NIGHT)
            }
            currentHdr && CameraMetadata.CONTROL_SCENE_MODE_HDR in availScenes -> {
                builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
                builder.set(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_HDR)
            }
            else -> {
                builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            }
        }

        // 8. Zoom
        applyZoom(builder, currentZoomRatio)
    }

    private fun applyZoom(builder: CaptureRequest.Builder, zoom: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        } else {
            val rect = activeCharacteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                ?: return
            val clamped = zoom.coerceAtLeast(1f)
            val cropW = (rect.width() / clamped).toInt()
            val cropH = (rect.height() / clamped).toInt()
            val left = (rect.width() - cropW) / 2
            val top = (rect.height() - cropH) / 2
            builder.set(
                CaptureRequest.SCALER_CROP_REGION,
                Rect(left, top, left + cropW, top + cropH)
            )
        }
    }

    private fun updateRepeatingRequest() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        runCatching {
            session.setRepeatingRequest(builder.build(), captureCallback, cameraHandler)
        }.onFailure { Log.w(TAG, "setRepeatingRequest failed: ${it.message}") }
    }

    private fun chooseOptimalStreamSize(supported: List<Size>, target: Size): Size {
        if (supported.isEmpty()) return Size(1920, 1080)
        supported.firstOrNull { it.width == target.width && it.height == target.height }?.let { return it }
        // Prefer 16:9 size closest to target without exceeding 4K
        val sixteenNine = supported.filter {
            val ratio = it.width.toFloat() / it.height.coerceAtLeast(1).toFloat()
            kotlin.math.abs(ratio - (16f / 9f)) < 0.08f && it.width <= target.width
        }
        return sixteenNine.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: supported.minByOrNull {
                kotlin.math.abs(it.width - target.width) + kotlin.math.abs(it.height - target.height)
            }
            ?: Size(1920, 1080)
    }

    private fun chooseBestFpsRange(ranges: List<Range<Int>>, targetFps: Int): Range<Int>? {
        if (ranges.isEmpty()) return null
        // Exact fixed FPS (e.g. [30, 30] or [60, 60]) for stable cinema frame pacing
        ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }?.let { return it }
        // Variable range peaking at targetFps
        ranges.filter { it.upper == targetFps }.maxByOrNull { it.lower }?.let { return it }
        // Closest upper FPS
        return ranges.minByOrNull { kotlin.math.abs(it.upper - targetFps) }
    }

    fun closeCamera() {
        cameraHandler.post { closeCameraInternal() }
    }

    private fun closeCameraInternal() {
        try {
            openCloseLock.acquire()
            runCatching { captureSession?.stopRepeating() }
            runCatching { captureSession?.close() }
            captureSession = null
            runCatching { cameraDevice?.close() }
            cameraDevice = null
            runCatching { jpegImageReader?.close() }
            jpegImageReader = null
            runCatching { segmentationImageReader?.close() }
            segmentationImageReader = null
            previewRequestBuilder = null
            _telemetry.value = _telemetry.value.copy(isCameraOpen = false)
        } catch (t: Throwable) {
            Log.w(TAG, "closeCameraInternal warning", t)
        } finally {
            openCloseLock.release()
        }
    }

    fun release() {
        closeCamera()
        cameraThread.quitSafely()
        sessionExecutor.shutdown()
    }

    companion object {
        private const val TAG = "Camera2Controller"
    }
}
