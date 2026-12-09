package com.example.devicecapabilities

import android.util.Range
import android.util.Size

enum class SupportStatus(val label: String) {
    SUPPORTED("Supported"),
    LIMITED("Limited"),
    NOT_SUPPORTED("Not Supported")
}

enum class CameraLensRole(val label: String, val zoomLabel: String) {
    REAR_MAIN("Rear Main", "1x"),
    REAR_ULTRA_WIDE("Rear Ultra-Wide", "0.6x"),
    REAR_TELE("Rear Telephoto", "2x"),
    FRONT("Front Camera", "1x")
}

data class VideoConfigOption(
    val width: Int,
    val height: Int,
    val fps: Int,
    val label: String,
    val status: SupportStatus,
    val detail: String
)

data class CameraLensCapabilities(
    val cameraId: String,
    val role: CameraLensRole,
    val lensFacing: Int,
    val sensorOrientation: Int,
    val hardwareLevelName: String,
    val focalLengthMm: Float,
    val maxPhotoSize: Size,
    val maxHighResPhotoSize: Size?,
    val maxPhotoMegapixels: Double,
    val supportedVideoSizes: List<Size>,
    val supportedFpsRanges: List<Range<Int>>,
    val highSpeedConfigs: List<String>,
    val supportsManualSensor: Boolean,
    val supportsManualPostProcessing: Boolean,
    val isoRange: Range<Int>?,
    val exposureTimeRangeNs: Range<Long>?,
    val exposureCompRange: Range<Int>?,
    val exposureCompStep: Float,
    val minFocusDistance: Float,
    val supportsManualFocus: Boolean,
    val supportsOis: Boolean,
    val supportsEis: Boolean,
    val supportsFlash: Boolean,
    val supportsRawDng: Boolean,
    val supportsUltraHdr: Boolean,
    val supportsTenBitDynamicRange: Boolean,
    val supportsNativeLogProfile: Boolean,
    val zoomRange: ClosedFloatingPointRange<Float>,
    val supportedFormats: List<String>,
    val videoProfiles: List<VideoConfigOption>
) {
    val supports200Mp: Boolean
        get() = maxPhotoMegapixels >= 180.0
}

data class EncoderCapabilityInfo(
    val codecName: String,
    val mimeType: String,
    val isHardwareAccelerated: Boolean,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxBitrateBps: Int,
    val maxFrameRateAt1080p: Double,
    val maxFrameRateAt4k: Double,
    val supports4k30: Boolean,
    val supports4k60: Boolean,
    val supports2k30: Boolean,
    val supports1080p60: Boolean
)

data class FeatureCapabilityItem(
    val category: String,
    val title: String,
    val status: SupportStatus,
    val details: String
)

data class DeviceCapabilityReport(
    val manufacturer: String,
    val model: String,
    val deviceCodeName: String,
    val socName: String,
    val androidVersion: String,
    val apiLevel: Int,
    val isVivoV60eTarget: Boolean,
    val lenses: List<CameraLensCapabilities>,
    val h264Encoder: EncoderCapabilityInfo?,
    val h265Encoder: EncoderCapabilityInfo?,
    val hasExternalMicConnected: Boolean,
    val supportsThermalApi: Boolean,
    val featureItems: List<FeatureCapabilityItem>,
    val scanTimestampMs: Long = System.currentTimeMillis()
) {
    fun lensForRole(role: CameraLensRole): CameraLensCapabilities? =
        lenses.firstOrNull { it.role == role }

    val primaryRearLens: CameraLensCapabilities?
        get() = lensForRole(CameraLensRole.REAR_MAIN) ?: lenses.firstOrNull()
}
