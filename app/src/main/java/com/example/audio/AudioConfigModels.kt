package com.example.audio

enum class AudioSourceOption(val label: String) {
    AUTO("Auto (Best Available)"),
    INTERNAL_CAMCORDER("Internal Camcorder Mic"),
    INTERNAL_MIC("Internal Primary Mic"),
    EXTERNAL_MIC("External Mic (USB/Wired/BT)")
}

data class AudioConfig(
    val sourceOption: AudioSourceOption = AudioSourceOption.AUTO,
    val stereoEnabled: Boolean = true,
    val windNoiseReduction: Boolean = true,
    val sampleRateHz: Int = 48_000,
    val bitrateBps: Int = 192_000
)

data class AudioMeterState(
    val peakDb: Float = -60f,
    val rmsDb: Float = -60f,
    val normalizedLevel: Float = 0f, // 0..1
    val isClipping: Boolean = false,
    val activeInputName: String = "Internal Mic",
    val externalMicAvailable: Boolean = false,
    val isStereoActive: Boolean = false
)
