package com.example.video

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import com.example.audio.AudioCaptureEngine
import com.example.audio.AudioMuxerSink
import com.example.devicecapabilities.DeviceCapabilityReport
import com.example.filters.CinemaGlRenderer
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ValidatedVideoSpec(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int,
    val codec: VideoCodecType,
    val adjustmentNotice: String? = null
)

/**
 * Real MediaCodec + MediaMuxer hardware video recording engine.
 * Encodes directly from the OpenGL ES CinemaGlRenderer input surface and muxes
 * synchronized AAC-LC audio into an MP4 file saved in Movies/V60CINEMAPRO via MediaStore.
 */
class CinemaVideoRecorder(
    private val context: Context,
    private val glRenderer: CinemaGlRenderer,
    private val audioEngine: AudioCaptureEngine
) {
    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val isRecordingFlag = AtomicBoolean(false)
    private val encodedFrameCounter = AtomicLong(0L)

    private var videoCodec: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var mediaMuxer: MediaMuxer? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var outputUri: Uri? = null
    private var videoDrainThread: Thread? = null

    private val muxerLock = Any()
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private var expectAudioTrack = false
    private var firstVideoPtsUs = -1L
    private var lastVideoPtsUs = 0L
    private var recordingStartWallMs = 0L

    fun validateConfig(
        config: VideoRecordingConfig,
        report: DeviceCapabilityReport?
    ): ValidatedVideoSpec {
        val notices = mutableListOf<String>()
        var chosenCodec = config.codec
        val encoderInfo = when (chosenCodec) {
            VideoCodecType.H265 -> report?.h265Encoder ?: run {
                notices += "H.265 encoder unavailable; switched to H.264"
                chosenCodec = VideoCodecType.H264
                report?.h264Encoder
            }
            VideoCodecType.H264 -> report?.h264Encoder ?: report?.h265Encoder
        }

        var w = config.resolution.width
        var h = config.resolution.height
        var fps = config.fps.fps

        if (encoderInfo != null) {
            if (w > encoderInfo.maxWidth || h > encoderInfo.maxHeight) {
                notices += "${config.resolution.shortLabel} exceeds hardware encoder limit; using 1080p"
                w = 1920
                h = 1080
            }
            if (w >= 3840 && fps >= 60 && !encoderInfo.supports4k60) {
                notices += "4K 60 FPS not supported by encoder; switched to 4K 30 FPS"
                fps = 30
            } else if (w >= 3840 && !encoderInfo.supports4k30) {
                notices += "4K 30 FPS not supported by encoder; switched to 1080p 30 FPS"
                w = 1920
                h = 1080
                fps = 30
            } else if (w >= 2560 && w < 3840 && !encoderInfo.supports2k30) {
                notices += "2K 30 FPS not supported by encoder; switched to 1080p 30 FPS"
                w = 1920
                h = 1080
                fps = 30
            } else if (w == 1920 && fps >= 60 && !encoderInfo.supports1080p60) {
                notices += "1080p 60 FPS not supported by encoder; switched to 1080p 30 FPS"
                fps = 30
            }
        }

        val maxSupportedBitrate = (encoderInfo?.maxBitrateBps ?: 60_000_000).coerceAtLeast(8_000_000)
        var targetBitrate = config.targetBitrateBps
        if (targetBitrate > maxSupportedBitrate) {
            notices += "Bitrate clamped to hardware limit (${maxSupportedBitrate / 1_000_000} Mbps)"
            targetBitrate = maxSupportedBitrate
        }

        return ValidatedVideoSpec(
            width = w,
            height = h,
            fps = fps,
            bitrateBps = targetBitrate,
            codec = chosenCodec,
            adjustmentNotice = notices.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        )
    }

    fun startRecording(
        config: VideoRecordingConfig,
        report: DeviceCapabilityReport?,
        orientationHintDegrees: Int,
        recordAudio: Boolean,
        onAdjusted: (String) -> Unit = {}
    ): Boolean {
        if (!isRecordingFlag.compareAndSet(false, true)) return false
        _recordingState.value = RecordingState.Starting

        val spec = validateConfig(config, report)
        spec.adjustmentNotice?.let(onAdjusted)

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${config.filenamePrefix}_${spec.height}p_${spec.fps}fps_$timestamp.mp4"

        return try {
            val (uri, pfd, muxer) = createOutputMuxer(fileName, orientationHintDegrees)
            outputUri = uri
            outputPfd = pfd
            mediaMuxer = muxer

            val videoFormat = MediaFormat.createVideoFormat(spec.codec.mimeType, spec.width, spec.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, spec.bitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, spec.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }

            val codec = MediaCodec.createEncoderByType(spec.codec.mimeType).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val inputSurf = codec.createInputSurface()
            codec.start()

            videoCodec = codec
            encoderInputSurface = inputSurf

            synchronized(muxerLock) {
                videoTrackIndex = -1
                audioTrackIndex = -1
                muxerStarted = false
                firstVideoPtsUs = -1L
                lastVideoPtsUs = 0L
                expectAudioTrack = recordAudio && !config.isTimeLapse && !config.isSlowMotion
            }

            encodedFrameCounter.set(0L)
            recordingStartWallMs = System.currentTimeMillis()
            val startNano = System.nanoTime()

            // Start audio track if applicable
            if (expectAudioTrack) {
                val audioOk = audioEngine.startRecording(startNano, object : AudioMuxerSink {
                    override fun onAudioFormatReady(format: MediaFormat) {
                        synchronized(muxerLock) {
                            val m = mediaMuxer ?: return
                            if (audioTrackIndex == -1 && !muxerStarted) {
                                audioTrackIndex = m.addTrack(format)
                                tryStartMuxerLocked()
                            }
                        }
                    }

                    override fun onAudioSampleReady(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
                        synchronized(muxerLock) {
                            if (!muxerStarted || audioTrackIndex == -1) return
                            val m = mediaMuxer ?: return
                            runCatching {
                                m.writeSampleData(audioTrackIndex, buffer, info)
                            }
                        }
                    }
                })
                if (!audioOk) {
                    synchronized(muxerLock) { expectAudioTrack = false }
                }
            }

            // Connect encoder surface to OpenGL ES CinemaGlRenderer
            glRenderer.attachEncoderSurface(
                surface = inputSurf,
                width = spec.width,
                height = spec.height,
                targetFps = spec.fps,
                timeLapseIntervalMs = if (config.isTimeLapse) config.timeLapseInterval.intervalMs else 0L,
                slowMotionFactor = if (config.isSlowMotion && spec.fps >= 60) 2 else 1,
                onFrameEncoded = {
                    val count = encodedFrameCounter.incrementAndGet()
                    val elapsed = System.currentTimeMillis() - recordingStartWallMs
                    _recordingState.value = RecordingState.Recording(
                        durationMs = elapsed,
                        encodedFrames = count,
                        actualWidth = spec.width,
                        actualHeight = spec.height,
                        actualFps = spec.fps,
                        actualBitrateMbps = spec.bitrateBps / 1_000_000,
                        codecLabel = spec.codec.label
                    )
                }
            )

            videoDrainThread = Thread({
                drainVideoEncoderLoop(codec)
            }, "V60VideoDrainThread").apply { start() }

            _recordingState.value = RecordingState.Recording(
                durationMs = 0L,
                encodedFrames = 0L,
                actualWidth = spec.width,
                actualHeight = spec.height,
                actualFps = spec.fps,
                actualBitrateMbps = spec.bitrateBps / 1_000_000,
                codecLabel = spec.codec.label
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start video recording", t)
            cleanupAfterFailure()
            _recordingState.value = RecordingState.Error(t.message ?: "Unable to initialize video encoder")
            false
        }
    }

    fun stopRecording(): Uri? {
        if (!isRecordingFlag.compareAndSet(true, false)) return null
        _recordingState.value = RecordingState.Stopping

        // Detach GL surface first so no new frames arrive during EOS
        glRenderer.detachEncoderSurface()

        // Signal end of stream to video encoder & stop audio encoder
        runCatching { videoCodec?.signalEndOfInputStream() }
        audioEngine.stopRecording()

        runCatching { videoDrainThread?.join(2500) }
        videoDrainThread = null

        val savedUri = outputUri
        var validOutput = false

        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching {
                    mediaMuxer?.stop()
                    validOutput = encodedFrameCounter.get() > 0L
                }.onFailure { Log.e(TAG, "MediaMuxer stop failed", it) }
            }
            runCatching { mediaMuxer?.release() }
            mediaMuxer = null
            muxerStarted = false
        }

        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null

        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null

        runCatching { outputPfd?.close() }
        outputPfd = null

        if (savedUri != null) {
            if (validOutput) {
                finalizeMediaStoreVideo(savedUri)
            } else {
                runCatching { context.contentResolver.delete(savedUri, null, null) }
            }
        }
        outputUri = null

        _recordingState.value = RecordingState.Idle
        return if (validOutput) savedUri else null
    }

    private fun drainVideoEncoderLoop(codec: MediaCodec) {
        val bufferInfo = MediaCodec.BufferInfo()
        val startDrainWall = System.currentTimeMillis()
        while (true) {
            val outIdx = try {
                codec.dequeueOutputBuffer(bufferInfo, 10_000L)
            } catch (t: Throwable) {
                break
            }

            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!isRecordingFlag.get()) {
                        // Wait briefly for EOS after stopping
                        if (System.currentTimeMillis() - startDrainWall > 1500 && !isRecordingFlag.get()) {
                            // Continue until EOS or timeout
                        }
                    }
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        val m = mediaMuxer ?: return
                        if (videoTrackIndex == -1 && !muxerStarted) {
                            videoTrackIndex = m.addTrack(codec.outputFormat)
                            tryStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIdx)
                    if (encodedData != null && bufferInfo.size > 0 &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        synchronized(muxerLock) {
                            // If audio hasn't arrived after 600ms, start muxer video-only to avoid dropping frames
                            if (!muxerStarted && videoTrackIndex != -1 &&
                                (System.currentTimeMillis() - recordingStartWallMs) > 600L
                            ) {
                                expectAudioTrack = false
                                tryStartMuxerLocked()
                            }

                            if (muxerStarted && videoTrackIndex != -1) {
                                val m = mediaMuxer
                                if (m != null) {
                                    if (firstVideoPtsUs < 0L) {
                                        firstVideoPtsUs = bufferInfo.presentationTimeUs
                                    }
                                    val normalizedPts = (bufferInfo.presentationTimeUs - firstVideoPtsUs)
                                        .coerceAtLeast(lastVideoPtsUs + 1L)
                                    lastVideoPtsUs = normalizedPts
                                    val copyInfo = MediaCodec.BufferInfo().apply {
                                        set(
                                            bufferInfo.offset,
                                            bufferInfo.size,
                                            normalizedPts,
                                            bufferInfo.flags
                                        )
                                    }
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    runCatching {
                                        m.writeSampleData(videoTrackIndex, encodedData, copyInfo)
                                    }
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun tryStartMuxerLocked() {
        if (muxerStarted) return
        val m = mediaMuxer ?: return
        val ready = videoTrackIndex != -1 && (!expectAudioTrack || audioTrackIndex != -1)
        if (ready) {
            m.start()
            muxerStarted = true
        }
    }

    private fun createOutputMuxer(
        displayName: String,
        orientationHint: Int
    ): Triple<Uri?, ParcelFileDescriptor?, MediaMuxer> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/V60CINEMAPRO"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create MediaStore video entry")
            val pfd = context.contentResolver.openFileDescriptor(uri, "rw")
                ?: throw IllegalStateException("Failed to open video file descriptor")
            val muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(orientationHint)
            Triple(uri, pfd, muxer)
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                "V60CINEMAPRO"
            ).apply { mkdirs() }
            val outFile = File(dir, displayName)
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer.setOrientationHint(orientationHint)
            Triple(Uri.fromFile(outFile), null, muxer)
        }
    }

    private fun finalizeMediaStoreVideo(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            runCatching { context.contentResolver.update(uri, values, null, null) }
        }
    }

    private fun cleanupAfterFailure() {
        isRecordingFlag.set(false)
        glRenderer.detachEncoderSurface()
        audioEngine.stopRecording()
        runCatching { videoCodec?.release() }
        videoCodec = null
        runCatching { encoderInputSurface?.release() }
        encoderInputSurface = null
        runCatching { mediaMuxer?.release() }
        mediaMuxer = null
        runCatching { outputPfd?.close() }
        outputPfd = null
        outputUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
        outputUri = null
    }

    companion object {
        private const val TAG = "CinemaVideoRecorder"
    }
}
