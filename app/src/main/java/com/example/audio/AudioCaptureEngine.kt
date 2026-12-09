package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AudioMuxerSink {
    fun onAudioFormatReady(format: MediaFormat)
    fun onAudioSampleReady(buffer: ByteBuffer, info: MediaCodec.BufferInfo)
}

/**
 * Professional audio monitoring and AAC-LC hardware encoding engine.
 * Supports internal camcorder/primary mic, external USB/Wired/BT mic detection & routing,
 * stereo capture, hardware wind/noise suppression, real-time dBFS metering, and A/V clock sync.
 */
class AudioCaptureEngine(private val context: Context) {

    private val _meterState = MutableStateFlow(AudioMeterState())
    val meterState: StateFlow<AudioMeterState> = _meterState.asStateFlow()

    private val isMonitoring = AtomicBoolean(false)
    private val isRecordingAudio = AtomicBoolean(false)

    private var monitorThread: Thread? = null
    private var encodeThread: Thread? = null

    @Volatile
    private var currentConfig = AudioConfig()

    @Volatile
    private var activeMuxerSink: AudioMuxerSink? = null
    @Volatile
    private var recordingStartTimeNs: Long = 0L

    fun updateConfig(config: AudioConfig) {
        currentConfig = config
        refreshInputDevices()
    }

    fun refreshInputDevices(): AudioDeviceInfo? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val inputs = am?.getDevices(AudioManager.GET_DEVICES_INPUTS).orEmpty()
        val external = inputs.firstOrNull { isExternalMic(it) }
        val activeName = when {
            currentConfig.sourceOption == AudioSourceOption.EXTERNAL_MIC && external != null ->
                external.productName?.toString()?.takeIf { it.isNotBlank() } ?: "External Mic"
            currentConfig.sourceOption == AudioSourceOption.AUTO && external != null ->
                external.productName?.toString()?.takeIf { it.isNotBlank() } ?: "External Mic"
            currentConfig.sourceOption == AudioSourceOption.INTERNAL_CAMCORDER -> "Camcorder Mic"
            else -> "Internal Mic"
        }
        _meterState.value = _meterState.value.copy(
            externalMicAvailable = external != null,
            activeInputName = activeName
        )
        return external
    }

    @SuppressLint("MissingPermission")
    fun startMonitoring() {
        if (isMonitoring.get() || isRecordingAudio.get()) return
        isMonitoring.set(true)
        monitorThread = Thread({
            val external = refreshInputDevices()
            val record = createAudioRecord(currentConfig, external) ?: run {
                isMonitoring.set(false)
                return@Thread
            }
            val suppressor = attachNoiseSuppressor(record, currentConfig.windNoiseReduction)
            val buffer = ShortArray(2048)
            try {
                record.startRecording()
                while (isMonitoring.get() && !isRecordingAudio.get()) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        updateMeters(buffer, read, record.channelCount > 1)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Audio monitor loop stopped: ${t.message}")
            } finally {
                runCatching { suppressor?.release() }
                runCatching { record.stop() }
                runCatching { record.release() }
                isMonitoring.set(false)
            }
        }, "V60AudioMonitorThread").apply { start() }
    }

    fun stopMonitoring() {
        isMonitoring.set(false)
        runCatching { monitorThread?.join(300) }
        monitorThread = null
    }

    @SuppressLint("MissingPermission")
    fun startRecording(startTimeNs: Long, sink: AudioMuxerSink): Boolean {
        stopMonitoring()
        if (!isRecordingAudio.compareAndSet(false, true)) return false

        recordingStartTimeNs = startTimeNs
        activeMuxerSink = sink

        val cfg = currentConfig
        val external = refreshInputDevices()
        val record = createAudioRecord(cfg, external) ?: run {
            isRecordingAudio.set(false)
            return false
        }

        val actualChannelCount = record.channelCount.coerceIn(1, 2)
        val actualSampleRate = record.sampleRate

        val codec = try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                actualSampleRate,
                actualChannelCount
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize AAC MediaCodec", t)
            record.release()
            isRecordingAudio.set(false)
            return false
        }

        val suppressor = attachNoiseSuppressor(record, cfg.windNoiseReduction)

        encodeThread = Thread({
            val pcmBytes = ByteArray(4096)
            val pcmShorts = ShortArray(2048)
            val bufferInfo = MediaCodec.BufferInfo()
            var totalSamplesEncoded = 0L

            try {
                record.startRecording()
                while (isRecordingAudio.get()) {
                    val readBytes = record.read(pcmBytes, 0, pcmBytes.size)
                    if (readBytes > 0) {
                        val sampleCount = readBytes / 2
                        for (i in 0 until sampleCount) {
                            val lo = pcmBytes[i * 2].toInt() and 0xFF
                            val hi = pcmBytes[i * 2 + 1].toInt()
                            pcmShorts[i] = ((hi shl 8) or lo).toShort()
                        }
                        updateMeters(pcmShorts, sampleCount, actualChannelCount > 1)

                        val inputIdx = codec.dequeueInputBuffer(10_000L)
                        if (inputIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inputIdx)
                            inBuf?.clear()
                            inBuf?.put(pcmBytes, 0, readBytes)
                            val ptsUs = (totalSamplesEncoded * 1_000_000L) / actualSampleRate
                            codec.queueInputBuffer(inputIdx, 0, readBytes, ptsUs, 0)
                            totalSamplesEncoded += (readBytes / (2 * actualChannelCount))
                        }
                    }
                    drainAudioEncoder(codec, bufferInfo, endOfStream = false)
                }

                // Signal EOS to AAC encoder
                val eosIdx = codec.dequeueInputBuffer(10_000L)
                if (eosIdx >= 0) {
                    val eosPtsUs = (totalSamplesEncoded * 1_000_000L) / actualSampleRate
                    codec.queueInputBuffer(eosIdx, 0, 0, eosPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
                drainAudioEncoder(codec, bufferInfo, endOfStream = true)
            } catch (t: Throwable) {
                Log.e(TAG, "Audio encoding loop error", t)
            } finally {
                runCatching { suppressor?.release() }
                runCatching { record.stop() }
                runCatching { record.release() }
                runCatching { codec.stop() }
                runCatching { codec.release() }
                activeMuxerSink = null
            }
        }, "V60AudioEncodeThread").apply { start() }

        return true
    }

    fun stopRecording() {
        isRecordingAudio.set(false)
        runCatching { encodeThread?.join(1500) }
        encodeThread = null
    }

    private fun drainAudioEncoder(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    activeMuxerSink?.onAudioFormatReady(codec.outputFormat)
                }
                outIdx >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outIdx)
                    if (encodedData != null && info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        encodedData.position(info.offset)
                        encodedData.limit(info.offset + info.size)
                        activeMuxerSink?.onAudioSampleReady(encodedData, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(cfg: AudioConfig, external: AudioDeviceInfo?): AudioRecord? {
        val audioSource = when (cfg.sourceOption) {
            AudioSourceOption.INTERNAL_CAMCORDER -> MediaRecorder.AudioSource.CAMCORDER
            AudioSourceOption.INTERNAL_MIC -> MediaRecorder.AudioSource.MIC
            AudioSourceOption.EXTERNAL_MIC -> MediaRecorder.AudioSource.MIC
            AudioSourceOption.AUTO -> MediaRecorder.AudioSource.CAMCORDER
        }

        val desiredChannel = if (cfg.stereoEnabled) {
            AudioFormat.CHANNEL_IN_STEREO
        } else {
            AudioFormat.CHANNEL_IN_MONO
        }

        val candidates = listOf(
            desiredChannel to cfg.sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO to cfg.sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO to 44_100
        )

        for ((channelConfig, rate) in candidates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val record = runCatching {
                AudioRecord(
                    audioSource,
                    rate,
                    channelConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull() ?: continue

            if (record.state == AudioRecord.STATE_INITIALIZED) {
                if ((cfg.sourceOption == AudioSourceOption.EXTERNAL_MIC || cfg.sourceOption == AudioSourceOption.AUTO) &&
                    external != null
                ) {
                    record.setPreferredDevice(external)
                }
                return record
            } else {
                record.release()
            }
        }
        return null
    }

    private fun attachNoiseSuppressor(record: AudioRecord, enabled: Boolean): NoiseSuppressor? {
        if (!enabled || !NoiseSuppressor.isAvailable()) return null
        return runCatching {
            NoiseSuppressor.create(record.audioSessionId)?.apply {
                this.enabled = true
            }
        }.getOrNull()
    }

    private fun updateMeters(samples: ShortArray, count: Int, isStereo: Boolean) {
        if (count <= 0) return
        var sumSq = 0.0
        var maxAbs = 0
        for (i in 0 until count) {
            val v = abs(samples[i].toInt())
            if (v > maxAbs) maxAbs = v
            sumSq += v.toDouble() * v.toDouble()
        }
        val rms = sqrt(sumSq / count)
        val peakDb = if (maxAbs > 0) (20.0 * log10(maxAbs / 32767.0)).toFloat().coerceIn(-60f, 0f) else -60f
        val rmsDb = if (rms > 0.0) (20.0 * log10(rms / 32767.0)).toFloat().coerceIn(-60f, 0f) else -60f
        val norm = ((rmsDb + 54f) / 54f).coerceIn(0f, 1f)
        _meterState.value = _meterState.value.copy(
            peakDb = peakDb,
            rmsDb = rmsDb,
            normalizedLevel = norm,
            isClipping = peakDb > -1.0f,
            isStereoActive = isStereo
        )
    }

    private fun isExternalMic(device: AudioDeviceInfo): Boolean {
        return device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                device.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    companion object {
        private const val TAG = "AudioCaptureEngine"
    }
}
