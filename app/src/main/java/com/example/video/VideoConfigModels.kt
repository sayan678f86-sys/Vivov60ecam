package com.example.video

enum class VideoResolution(
    val width: Int,
    val height: Int,
    val shortLabel: String,
    val fullLabel: String
) {
    FHD_1080P(1920, 1080, "1080p", "1080p Full HD (1920×1080)"),
    QHD_2K(2560, 1440, "2K", "2K QHD (2560×1440)"),
    UHD_4K(3840, 2160, "4K", "4K UHD (3840×2160)")
}

enum class VideoFps(val fps: Int, val label: String) {
    FPS_24(24, "24 FPS"),
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS"),
    FPS_120(120, "120 FPS")
}

enum class BitratePreset(val label: String) {
    STANDARD("Standard"),
    HIGH("High"),
    PROFESSIONAL("Professional");

    fun targetBitrateMbps(resolution: VideoResolution): Int = when (resolution) {
        VideoResolution.FHD_1080P -> when (this) {
            STANDARD -> 12
            HIGH -> 20
            PROFESSIONAL -> 30
        }
        VideoResolution.QHD_2K -> when (this) {
            STANDARD -> 24
            HIGH -> 30
            PROFESSIONAL -> 40
        }
        VideoResolution.UHD_4K -> when (this) {
            STANDARD -> 35
            HIGH -> 45
            PROFESSIONAL -> 60
        }
    }

    fun targetBitrateBps(resolution: VideoResolution): Int =
        targetBitrateMbps(resolution) * 1_000_000
}

enum class VideoCodecType(val label: String, val mimeType: String) {
    H264("H.264", "video/avc"),
    H265("H.265", "video/hevc")
}

enum class TimeLapseInterval(val intervalMs: Long, val label: String) {
    HALF_SEC(500L, "0.5s"),
    ONE_SEC(1000L, "1s"),
    TWO_SEC(2000L, "2s"),
    FIVE_SEC(5000L, "5s")
}

data class VideoRecordingConfig(
    val resolution: VideoResolution = VideoResolution.FHD_1080P,
    val fps: VideoFps = VideoFps.FPS_30,
    val bitratePreset: BitratePreset = BitratePreset.HIGH,
    val codec: VideoCodecType = VideoCodecType.H264,
    val isSlowMotion: Boolean = false,
    val isTimeLapse: Boolean = false,
    val timeLapseInterval: TimeLapseInterval = TimeLapseInterval.ONE_SEC,
    val filenamePrefix: String = "V60_VID"
) {
    val targetBitrateBps: Int
        get() = bitratePreset.targetBitrateBps(resolution)
}

sealed class RecordingState {
    data object Idle : RecordingState()
    data object Starting : RecordingState()
    data class Recording(
        val durationMs: Long,
        val encodedFrames: Long,
        val actualWidth: Int,
        val actualHeight: Int,
        val actualFps: Int,
        val actualBitrateMbps: Int,
        val codecLabel: String,
        val isPaused: Boolean = false
    ) : RecordingState()
    data object Stopping : RecordingState()
    data class Error(val message: String) : RecordingState()
}
