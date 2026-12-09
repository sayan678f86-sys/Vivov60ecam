package com.example.camera

enum class ShootingMode(val label: String, val isVideoMode: Boolean) {
    PHOTO("PHOTO", false),
    VIDEO("VIDEO", true),
    PRO_VIDEO("PRO VIDEO", true),
    CINEMATIC("CINEMATIC", true),
    PORTRAIT("PORTRAIT", false),
    SLOW_MOTION("SLOW-MO", true),
    TIME_LAPSE("TIME-LAPSE", true)
}

enum class FlashMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("TORCH")
}

enum class GridMode(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3×3 Grid"),
    GOLDEN_RATIO("Golden"),
    CENTER_CROSSHAIR("Center"),
    CINEMA_239("2.39:1")
}

enum class ThermalLevel(val label: String, val shouldWarn: Boolean) {
    NOMINAL("Normal", false),
    LIGHT("Warm", false),
    MODERATE("Elevated", true),
    SEVERE("High Heat", true),
    CRITICAL("Overheating", true)
}

data class ManualControlsState(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterDenominator: Int = 60, // e.g., 60 => 1/60s
    val whiteBalanceAuto: Boolean = true,
    val kelvin: Int = 5600,
    val focusAuto: Boolean = true,
    val focusDistanceNormalized: Float = 0.0f, // 0f = infinity, 1f = closest macro
    val exposureCompIndex: Int = 0,
    val aeLocked: Boolean = false,
    val afLocked: Boolean = false,
    val showHistogram: Boolean = false,
    val showZebra: Boolean = false,
    val showFocusPeaking: Boolean = false
) {
    val shutterSpeedNs: Long
        get() = 1_000_000_000L / shutterDenominator.coerceAtLeast(1)

    val formattedShutter: String
        get() = if (shutterAuto) "AUTO" else "1/$shutterDenominator"

    val formattedIso: String
        get() = if (isoAuto) "AUTO" else isoValue.toString()

    val formattedKelvin: String
        get() = if (whiteBalanceAuto) "AUTO" else "${kelvin}K"

    companion object {
        val STANDARD_ISOS = listOf(50, 100, 200, 400, 800, 1600, 3200)
        val STANDARD_SHUTTERS = listOf(30, 50, 60, 100, 120, 250, 500, 1000)
        val STANDARD_KELVINS = listOf(2800, 3200, 4000, 4500, 5000, 5600, 6500)
    }
}

data class FocusPointUi(
    val normalizedX: Float,
    val normalizedY: Float,
    val isLocked: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class LevelState(
    val rollDegrees: Float = 0f,
    val pitchDegrees: Float = 0f,
    val isLevel: Boolean = true
)

data class StorageInfo(
    val availableBytes: Long = 0L,
    val totalBytes: Long = 0L
) {
    val availableGb: Double get() = availableBytes / (1024.0 * 1024.0 * 1024.0)
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            ((totalBytes - availableBytes).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f

    fun estimatedRecordingMinutes(bitrateBps: Int): Int {
        if (bitrateBps <= 0 || availableBytes <= 0L) return 0
        val bytesPerSecond = (bitrateBps + 192_000) / 8.0
        val seconds = (availableBytes * 0.92) / bytesPerSecond
        return (seconds / 60.0).toInt().coerceAtLeast(0)
    }
}
