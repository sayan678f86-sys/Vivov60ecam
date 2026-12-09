package com.example.filters

import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.example.cinematic.CinematicBlurConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class RenderPipelineState(
    val preset: CinematicPreset = BuiltInCinemaPresets.NONE,
    val grading: ColorGradingParams = ColorGradingParams(),
    val logConfig: LogProfileConfig = LogProfileConfig(),
    val blurConfig: CinematicBlurConfig = CinematicBlurConfig(),
    val bokehModeActive: Boolean = false,
    val zebraEnabled: Boolean = false,
    val peakingEnabled: Boolean = false,
    val histogramEnabled: Boolean = false,
    val mirrorFrontCamera: Boolean = false
)

/**
 * Dedicated OpenGL ES 2.0 real-time cinema renderer.
 * Feeds Camera2 frames through a single SurfaceTexture and outputs concurrently to:
 * 1) Preview Surface (with Rec.709 monitoring LUT, Zebra, Focus Peaking, AI Bokeh, Color Grade)
 * 2) MediaCodec Encoder Surface (with baked Color Grade, Flat/LOG profile, and AI Bokeh — zero HUD overlays)
 */
class CinemaGlRenderer(
    private val onHistogramUpdated: (FloatArray) -> Unit = {}
) {
    private val renderThread = HandlerThread("V60CinemaGlThread").apply { start() }
    private val glHandler = Handler(renderThread.looper)

    private var eglCore: EglCore? = null
    private var dummySurface: EGLSurface? = null
    private var previewEglSurface: EGLSurface? = null
    private var encoderEglSurface: EGLSurface? = null

    private var previewWidth = 1080
    private var previewHeight = 1920
    private var encoderWidth = 1920
    private var encoderHeight = 1080
    private var cameraBufferWidth = 1920
    private var cameraBufferHeight = 1080

    private var program = 0
    private var oesTextureId = 0
    private var maskTextureId = 0
    private var cameraSurfaceTexture: SurfaceTexture? = null
    private var cameraInputSurface: Surface? = null

    private val texMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val startTimeMs = System.currentTimeMillis()
    private val released = AtomicBoolean(false)

    private val pipelineStateRef = AtomicReference(RenderPipelineState())

    // Time-lapse & recording frame pacing
    @Volatile
    private var isRecordingEncoderActive = false
    @Volatile
    private var timeLapseIntervalMs = 0L
    @Volatile
    private var lastTimeLapseCaptureMs = 0L
    @Volatile
    private var recordedFrameCount = 0L
    @Volatile
    private var recordingTargetFps = 30
    @Volatile
    private var slowMotionFactor = 1
    @Volatile
    private var onFrameEncodedCallback: (() -> Unit)? = null

    // Segmentation mask upload staging
    private val maskLock = Any()
    private var pendingMaskBytes: ByteArray? = null
    private var pendingMaskWidth = 0
    private var pendingMaskHeight = 0
    private var maskDirty = false

    // Lightweight histogram readback buffer
    private var histFrameCounter = 0
    private var histPixelBuffer: ByteBuffer? = null

    // Attribute & uniform locations
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uMvpMatrixLoc = -1
    private var uTexMatrixLoc = -1
    private var uCameraTexLoc = -1
    private var uMaskTexLoc = -1
    private var uTexelSizeLoc = -1
    private var uIntensityLoc = -1
    private var uContrastLoc = -1
    private var uSaturationLoc = -1
    private var uTemperatureLoc = -1
    private var uTintLoc = -1
    private var uHighlightsLoc = -1
    private var uShadowsLoc = -1
    private var uFadeLoc = -1
    private var uSharpnessLoc = -1
    private var uMonochromeLoc = -1
    private var uShadowTintLoc = -1
    private var uHighlightTintLoc = -1
    private var uLogEnabledLoc = -1
    private var uLogMonitorLutLoc = -1
    private var uIsPreviewLoc = -1
    private var uZebraEnabledLoc = -1
    private var uPeakingEnabledLoc = -1
    private var uTimeSecLoc = -1
    private var uBokehEnabledLoc = -1
    private var uBokehRadiusLoc = -1
    private var uBokehEdgeRefineLoc = -1
    private var uBokehStyleLoc = -1
    private var uMaskMirrorXLoc = -1

    private val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_VERTICES)
        .apply { position(0) }

    private val texCoordBuffer: FloatBuffer = ByteBuffer.allocateDirect(QUAD_TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(QUAD_TEX_COORDS)
        .apply { position(0) }

    private var currentPreviewSurfaceObj: Surface? = null
    private val previewSurfaceActive = AtomicBoolean(false)
    private var sensorOrientationDegrees = 90

    private fun ensureEglInitializedLocked() {
        if (eglCore != null) return
        val core = EglCore()
        eglCore = core
        dummySurface = core.createOffscreenSurface(16, 16)
        core.makeCurrent(dummySurface!!)
        initGlResources()
    }

    private fun detachPreviewSurfaceLocked() {
        previewSurfaceActive.set(false)
        val core = eglCore
        if (core != null) {
            dummySurface?.let { core.makeCurrent(it) } ?: core.makeNothingCurrent()
            core.releaseSurface(previewEglSurface)
            core.clearError()
        }
        previewEglSurface = null
        currentPreviewSurfaceObj = null
    }

    fun initialize(bufferWidth: Int, bufferHeight: Int, sensorOrientation: Int = 90): Surface? {
        cameraBufferWidth = bufferWidth.coerceAtLeast(320)
        cameraBufferHeight = bufferHeight.coerceAtLeast(240)
        sensorOrientationDegrees = sensorOrientation
        val latch = CountDownLatch(1)
        glHandler.post {
            try {
                ensureEglInitializedLocked()
                cameraSurfaceTexture?.setDefaultBufferSize(cameraBufferWidth, cameraBufferHeight)
                // Attach pending preview surface if SurfaceView became ready before camera open
                val pending = currentPreviewSurfaceObj
                if (previewEglSurface == null && pending != null && pending.isValid && previewWidth > 0 && previewHeight > 0) {
                    runCatching {
                        previewEglSurface = eglCore?.createWindowSurface(pending)
                        previewSurfaceActive.set(previewEglSurface != null)
                    }.onFailure { Log.e(TAG, "Failed to attach deferred preview surface", it) }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "EGL init error", t)
            } finally {
                latch.countDown()
            }
        }
        latch.await(2, TimeUnit.SECONDS)
        return cameraInputSurface
    }

    fun updateCameraBufferSize(width: Int, height: Int) {
        cameraBufferWidth = width.coerceAtLeast(320)
        cameraBufferHeight = height.coerceAtLeast(240)
        glHandler.post {
            cameraSurfaceTexture?.setDefaultBufferSize(cameraBufferWidth, cameraBufferHeight)
        }
    }

    fun setPreviewSurface(surface: Surface?, width: Int, height: Int) {
        if (surface == null) {
            // Immediately block any in-flight frame from drawing to the dying Surface,
            // then synchronously detach & destroy the EGLSurface BEFORE surfaceDestroyed() returns
            // so Android never frees a Surface BufferQueue while a buffer is still dequeued.
            previewSurfaceActive.set(false)
            if (released.get() || !renderThread.isAlive) return
            if (Thread.currentThread() === renderThread) {
                detachPreviewSurfaceLocked()
                return
            }
            val latch = CountDownLatch(1)
            val posted = glHandler.post {
                try {
                    detachPreviewSurfaceLocked()
                } finally {
                    latch.countDown()
                }
            }
            if (posted) {
                runCatching { latch.await(1500, TimeUnit.MILLISECONDS) }
            }
            return
        }

        glHandler.post {
            if (released.get()) return@post
            // If only size changed on the exact same Surface, just update viewport dimensions
            if (surface === currentPreviewSurfaceObj && previewEglSurface != null && width > 0 && height > 0) {
                previewWidth = width
                previewHeight = height
                previewSurfaceActive.set(surface.isValid)
                return@post
            }

            if (width > 0 && height > 0) {
                previewWidth = width
                previewHeight = height
            }

            runCatching {
                ensureEglInitializedLocked()
                detachPreviewSurfaceLocked()
                val core = eglCore ?: return@runCatching
                currentPreviewSurfaceObj = surface
                if (surface.isValid && width > 0 && height > 0) {
                    previewEglSurface = core.createWindowSurface(surface)
                    // Keep dummySurface current until an actual frame draws, so no window buffer is held dequeued idle
                    dummySurface?.let { core.makeCurrent(it) }
                    previewSurfaceActive.set(previewEglSurface != null)
                }
            }.onFailure {
                previewSurfaceActive.set(false)
                Log.e(TAG, "Failed to attach preview surface", it)
            }
        }
    }

    fun attachEncoderSurface(
        surface: Surface,
        width: Int,
        height: Int,
        targetFps: Int,
        timeLapseIntervalMs: Long = 0L,
        slowMotionFactor: Int = 1,
        onFrameEncoded: () -> Unit
    ) {
        val latch = CountDownLatch(1)
        glHandler.post {
            val core = eglCore
            if (core != null && surface.isValid) {
                encoderEglSurface?.let { core.releaseSurface(it) }
                runCatching {
                    encoderEglSurface = core.createWindowSurface(surface)
                    encoderWidth = width
                    encoderHeight = height
                    recordingTargetFps = targetFps.coerceAtLeast(1)
                    this.timeLapseIntervalMs = timeLapseIntervalMs
                    this.lastTimeLapseCaptureMs = 0L
                    this.slowMotionFactor = slowMotionFactor.coerceAtLeast(1)
                    this.recordedFrameCount = 0L
                    this.onFrameEncodedCallback = onFrameEncoded
                    this.isRecordingEncoderActive = true
                }.onFailure { Log.e(TAG, "Failed to attach encoder surface", it) }
            }
            latch.countDown()
        }
        latch.await(1500, TimeUnit.MILLISECONDS)
    }

    fun detachEncoderSurface() {
        val latch = CountDownLatch(1)
        glHandler.post {
            isRecordingEncoderActive = false
            onFrameEncodedCallback = null
            val core = eglCore
            encoderEglSurface?.let {
                dummySurface?.let { d -> core?.makeCurrent(d) }
                core?.releaseSurface(it)
            }
            encoderEglSurface = null
            latch.countDown()
        }
        latch.await(1500, TimeUnit.MILLISECONDS)
    }

    fun updatePipelineState(state: RenderPipelineState) {
        pipelineStateRef.set(state)
    }

    fun updateSegmentationMask(bytes: ByteArray, width: Int, height: Int) {
        synchronized(maskLock) {
            pendingMaskBytes = bytes
            pendingMaskWidth = width
            pendingMaskHeight = height
            maskDirty = true
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        val latch = CountDownLatch(1)
        glHandler.post {
            runCatching {
                isRecordingEncoderActive = false
                cameraInputSurface?.release()
                cameraInputSurface = null
                cameraSurfaceTexture?.setOnFrameAvailableListener(null)
                cameraSurfaceTexture?.release()
                cameraSurfaceTexture = null

                val core = eglCore
                if (core != null) {
                    dummySurface?.let { core.makeCurrent(it) }
                    if (program != 0) GLES20.glDeleteProgram(program)
                    val textures = intArrayOf(oesTextureId, maskTextureId)
                    GLES20.glDeleteTextures(2, textures, 0)
                    core.releaseSurface(previewEglSurface)
                    core.releaseSurface(encoderEglSurface)
                    core.releaseSurface(dummySurface)
                    core.release()
                }
                eglCore = null
            }
            latch.countDown()
        }
        latch.await(1500, TimeUnit.MILLISECONDS)
        renderThread.quitSafely()
    }

    private fun initGlResources() {
        program = buildProgram(CinemaShaders.VERTEX_SHADER, CinemaShaders.FRAGMENT_SHADER)
        aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        uMvpMatrixLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        uTexMatrixLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
        uCameraTexLoc = GLES20.glGetUniformLocation(program, "uCameraTex")
        uMaskTexLoc = GLES20.glGetUniformLocation(program, "uMaskTex")
        uTexelSizeLoc = GLES20.glGetUniformLocation(program, "uTexelSize")
        uIntensityLoc = GLES20.glGetUniformLocation(program, "uIntensity")
        uContrastLoc = GLES20.glGetUniformLocation(program, "uContrast")
        uSaturationLoc = GLES20.glGetUniformLocation(program, "uSaturation")
        uTemperatureLoc = GLES20.glGetUniformLocation(program, "uTemperature")
        uTintLoc = GLES20.glGetUniformLocation(program, "uTint")
        uHighlightsLoc = GLES20.glGetUniformLocation(program, "uHighlights")
        uShadowsLoc = GLES20.glGetUniformLocation(program, "uShadows")
        uFadeLoc = GLES20.glGetUniformLocation(program, "uFade")
        uSharpnessLoc = GLES20.glGetUniformLocation(program, "uSharpness")
        uMonochromeLoc = GLES20.glGetUniformLocation(program, "uMonochrome")
        uShadowTintLoc = GLES20.glGetUniformLocation(program, "uShadowTint")
        uHighlightTintLoc = GLES20.glGetUniformLocation(program, "uHighlightTint")
        uLogEnabledLoc = GLES20.glGetUniformLocation(program, "uLogEnabled")
        uLogMonitorLutLoc = GLES20.glGetUniformLocation(program, "uLogMonitorLut")
        uIsPreviewLoc = GLES20.glGetUniformLocation(program, "uIsPreview")
        uZebraEnabledLoc = GLES20.glGetUniformLocation(program, "uZebraEnabled")
        uPeakingEnabledLoc = GLES20.glGetUniformLocation(program, "uPeakingEnabled")
        uTimeSecLoc = GLES20.glGetUniformLocation(program, "uTimeSec")
        uBokehEnabledLoc = GLES20.glGetUniformLocation(program, "uBokehEnabled")
        uBokehRadiusLoc = GLES20.glGetUniformLocation(program, "uBokehRadius")
        uBokehEdgeRefineLoc = GLES20.glGetUniformLocation(program, "uBokehEdgeRefine")
        uBokehStyleLoc = GLES20.glGetUniformLocation(program, "uBokehStyle")
        uMaskMirrorXLoc = GLES20.glGetUniformLocation(program, "uMaskMirrorX")

        val textures = IntArray(2)
        GLES20.glGenTextures(2, textures, 0)
        oesTextureId = textures[0]
        maskTextureId = textures[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        // Initialize 1x1 full-foreground fallback mask texture so shader always has valid sampler
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val initMask = ByteBuffer.allocateDirect(1).put(0xFF.toByte()).apply { position(0) }
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE,
            1, 1, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, initMask
        )

        // Temporarily unbind EGL context while constructing SurfaceTexture so AOSP JNI
        // does not query unsupported EGL_PROTECTED_CONTENT_EXT (0x32c0) on emulator drivers.
        // SurfaceTexture automatically binds to our context on the first updateTexImage().
        eglCore?.makeNothingCurrent()
        val st = SurfaceTexture(oesTextureId).apply {
            setDefaultBufferSize(cameraBufferWidth, cameraBufferHeight)
            setOnFrameAvailableListener({ onFrameAvailable() }, glHandler)
        }
        dummySurface?.let { eglCore?.makeCurrent(it) }
        eglCore?.clearError()
        cameraSurfaceTexture = st
        cameraInputSurface = Surface(st)
    }

    private fun onFrameAvailable() {
        if (released.get()) return
        val core = eglCore ?: return
        val st = cameraSurfaceTexture ?: return
        val dummy = dummySurface ?: return

        // Always update SurfaceTexture and mask on the offscreen pbuffer surface, never leaving
        // a window EGLSurface bound between frames (which would hold a dequeued BufferQueue slot).
        if (!core.makeCurrent(dummy)) return
        try {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        } catch (t: Throwable) {
            return
        }

        uploadMaskIfDirty()
        val state = pipelineStateRef.get()

        // 1. Render to Preview Surface (includes Rec.709 monitoring LUT, Zebra, Focus Peaking)
        val pSurf = previewEglSurface
        val nativePreview = currentPreviewSurfaceObj
        if (previewSurfaceActive.get() && pSurf != null && nativePreview != null && nativePreview.isValid &&
            previewWidth > 0 && previewHeight > 0
        ) {
            var swapOk = true
            try {
                if (core.makeCurrent(pSurf)) {
                    GLES20.glViewport(0, 0, previewWidth, previewHeight)
                    val rotated = sensorOrientationDegrees == 90 || sensorOrientationDegrees == 270
                    computeCenterCropMatrix(
                        srcW = if (rotated) cameraBufferHeight else cameraBufferWidth,
                        srcH = if (rotated) cameraBufferWidth else cameraBufferHeight,
                        dstW = previewWidth,
                        dstH = previewHeight,
                        mirrorX = false
                    )
                    drawQuad(state, isPreview = true, targetW = previewWidth, targetH = previewHeight)

                    if (state.histogramEnabled) {
                        histFrameCounter++
                        if (histFrameCounter % 8 == 0) {
                            computeHistogramSample(previewWidth, previewHeight)
                        }
                    }
                    swapOk = core.swapBuffers(pSurf)
                }
            } catch (t: Throwable) {
                swapOk = false
                Log.w(TAG, "Preview draw failed, detaching surface", t)
            } finally {
                // Immediately unbind preview window surface back to pbuffer so no buffer remains dequeued
                core.makeCurrent(dummy)
            }
            if (!swapOk) {
                detachPreviewSurfaceLocked()
            }
        }

        // 2. Render to MediaCodec Encoder Surface (clean baked color grade / Flat LOG / AI bokeh)
        if (isRecordingEncoderActive) {
            encoderEglSurface?.let { encSurf ->
                val nowMs = System.currentTimeMillis()
                val shouldEncode = if (timeLapseIntervalMs > 0L) {
                    (nowMs - lastTimeLapseCaptureMs) >= timeLapseIntervalMs
                } else {
                    true
                }

                if (shouldEncode) {
                    lastTimeLapseCaptureMs = nowMs
                    try {
                        if (core.makeCurrent(encSurf)) {
                            GLES20.glViewport(0, 0, encoderWidth, encoderHeight)
                            Matrix.setIdentityM(mvpMatrix, 0)
                            drawQuad(state, isPreview = false, targetW = encoderWidth, targetH = encoderHeight)

                            val ptsNs = if (timeLapseIntervalMs > 0L || slowMotionFactor > 1) {
                                val effectiveFps = (recordingTargetFps / slowMotionFactor).coerceAtLeast(1)
                                recordedFrameCount * (1_000_000_000L / effectiveFps)
                            } else {
                                System.nanoTime()
                            }
                            core.setPresentationTime(encSurf, ptsNs)
                            if (core.swapBuffers(encSurf)) {
                                recordedFrameCount++
                                onFrameEncodedCallback?.invoke()
                            }
                        }
                    } finally {
                        core.makeCurrent(dummy)
                    }
                }
            }
        }
    }

    private fun uploadMaskIfDirty() {
        val bytes: ByteArray?
        val w: Int
        val h: Int
        synchronized(maskLock) {
            if (!maskDirty || pendingMaskBytes == null) return
            bytes = pendingMaskBytes
            w = pendingMaskWidth
            h = pendingMaskHeight
            maskDirty = false
        }
        val data = bytes ?: return
        if (w <= 0 || h <= 0) return

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTextureId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        val buf = ByteBuffer.wrap(data)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE,
            w, h, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, buf
        )
    }

    private fun drawQuad(state: RenderPipelineState, isPreview: Boolean, targetW: Int, targetH: Int) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(uCameraTexLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTextureId)
        GLES20.glUniform1i(uMaskTexLoc, 1)

        GLES20.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uTexMatrixLoc, 1, false, texMatrix, 0)
        GLES20.glUniform2f(uTexelSizeLoc, 1f / targetW.coerceAtLeast(1), 1f / targetH.coerceAtLeast(1))

        val p = state.preset
        val g = state.grading
        GLES20.glUniform1f(uIntensityLoc, g.intensity)
        GLES20.glUniform1f(uContrastLoc, (p.baseContrast + g.contrast).coerceIn(-0.6f, 0.7f))
        GLES20.glUniform1f(uSaturationLoc, (p.baseSaturation + g.saturation).coerceIn(-1.0f, 1.0f))
        GLES20.glUniform1f(uTemperatureLoc, (p.baseTemperature + g.temperature).coerceIn(-1.0f, 1.0f))
        GLES20.glUniform1f(uTintLoc, (p.baseTint + g.tint).coerceIn(-1.0f, 1.0f))
        GLES20.glUniform1f(uHighlightsLoc, (p.baseHighlights + g.highlights).coerceIn(-0.6f, 0.6f))
        GLES20.glUniform1f(uShadowsLoc, (p.baseShadows + g.shadows).coerceIn(-0.6f, 0.6f))
        GLES20.glUniform1f(uFadeLoc, (p.baseFade + g.fade).coerceIn(0f, 0.35f))
        GLES20.glUniform1f(uSharpnessLoc, (p.baseSharpness + g.sharpness).coerceIn(0f, 1.0f))
        GLES20.glUniform1f(uMonochromeLoc, if (p.monochrome) 1f else 0f)
        GLES20.glUniform3f(uShadowTintLoc, p.shadowTintR, p.shadowTintG, p.shadowTintB)
        GLES20.glUniform3f(uHighlightTintLoc, p.highlightTintR, p.highlightTintG, p.highlightTintB)

        GLES20.glUniform1f(uLogEnabledLoc, if (state.logConfig.isLogEnabled) 1f else 0f)
        GLES20.glUniform1f(uLogMonitorLutLoc, if (state.logConfig.isMonitoringLutEnabled) 1f else 0f)
        GLES20.glUniform1f(uIsPreviewLoc, if (isPreview) 1f else 0f)

        GLES20.glUniform1f(uZebraEnabledLoc, if (isPreview && state.zebraEnabled) 1f else 0f)
        GLES20.glUniform1f(uPeakingEnabledLoc, if (isPreview && state.peakingEnabled) 1f else 0f)
        GLES20.glUniform1f(uTimeSecLoc, (System.currentTimeMillis() - startTimeMs) / 1000f)

        val bokehActive = state.bokehModeActive && state.blurConfig.isEnabled
        GLES20.glUniform1f(uBokehEnabledLoc, if (bokehActive) 1f else 0f)
        GLES20.glUniform1f(uBokehRadiusLoc, state.blurConfig.effectiveBlurAmount)
        GLES20.glUniform1f(uBokehEdgeRefineLoc, state.blurConfig.edgeRefinement)
        GLES20.glUniform1i(uBokehStyleLoc, state.blurConfig.bokehStyle.shaderMode)
        GLES20.glUniform1f(uMaskMirrorXLoc, if (state.mirrorFrontCamera) 1f else 0f)

        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        texCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    private fun computeCenterCropMatrix(srcW: Int, srcH: Int, dstW: Int, dstH: Int, mirrorX: Boolean) {
        Matrix.setIdentityM(mvpMatrix, 0)
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return
        val srcRatio = srcW.toFloat() / srcH.toFloat()
        val dstRatio = dstW.toFloat() / dstH.toFloat()
        var scaleX = 1f
        var scaleY = 1f
        if (srcRatio > dstRatio) {
            scaleX = srcRatio / dstRatio
        } else {
            scaleY = dstRatio / srcRatio
        }
        if (mirrorX) scaleX = -scaleX
        Matrix.scaleM(mvpMatrix, 0, scaleX, scaleY, 1f)
    }

    private fun computeHistogramSample(w: Int, h: Int) {
        val sampleW = 48
        val sampleH = 48
        if (w < sampleW || h < sampleH) return
        val buf = histPixelBuffer ?: ByteBuffer.allocateDirect(sampleW * sampleH * 4)
            .order(ByteOrder.nativeOrder())
            .also { histPixelBuffer = it }
        buf.position(0)
        val x = (w - sampleW) / 2
        val y = (h - sampleH) / 2
        GLES20.glReadPixels(x, y, sampleW, sampleH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        val bins = FloatArray(32)
        var maxBin = 1f
        val count = sampleW * sampleH
        for (i in 0 until count step 2) {
            val idx = i * 4
            val r = buf.get(idx).toInt() and 0xFF
            val g = buf.get(idx + 1).toInt() and 0xFF
            val b = buf.get(idx + 2).toInt() and 0xFF
            val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).toInt().coerceIn(0, 255)
            val binIdx = (luma * 31) / 255
            bins[binIdx] += 1f
            if (bins[binIdx] > maxBin) maxBin = bins[binIdx]
        }
        for (i in bins.indices) {
            bins[i] = (bins[i] / maxBin).coerceIn(0f, 1f)
        }
        onHistogramUpdated(bins)
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vShader)
        GLES20.glAttachShader(prog, fShader)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val err = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            throw RuntimeException("OpenGL program link failed: $err")
        }
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val err = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("OpenGL shader compile failed: $err")
        }
        return shader
    }

    companion object {
        private const val TAG = "CinemaGlRenderer"

        private val QUAD_VERTICES = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )

        private val QUAD_TEX_COORDS = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
        )
    }
}
