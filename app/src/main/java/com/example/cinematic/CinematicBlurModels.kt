package com.example.cinematic

enum class BokehAperturePreset(
    val label: String,
    val blurRadiusPx: Float
) {
    OFF("OFF", 0f),
    F1_4("f/1.4", 1.0f),
    F1_8("f/1.8", 0.82f),
    F2_0("f/2.0", 0.68f),
    F2_8("f/2.8", 0.50f),
    F4_0("f/4.0", 0.34f),
    F5_6("f/5.6", 0.20f)
}

enum class BokehStyle(val label: String, val shaderMode: Int) {
    NATURAL("Natural", 0),
    SOFT_CINEMATIC("Soft Cinema", 1),
    CIRCULAR("Circular Disc", 2),
    STRONG("Strong Blur", 3)
}

data class CinematicBlurConfig(
    val aperturePreset: BokehAperturePreset = BokehAperturePreset.F1_8,
    val bokehStyle: BokehStyle = BokehStyle.SOFT_CINEMATIC,
    val blurStrengthMultiplier: Float = 1.0f, // 0.3..1.5
    val edgeRefinement: Float = 0.65f,        // 0.0..1.0 soft edge feathering
    val subjectDetected: Boolean = false,
    val segmentationLatencyMs: Long = 0L,
    val performanceNotice: String? = null
) {
    val effectiveBlurAmount: Float
        get() = (aperturePreset.blurRadiusPx * blurStrengthMultiplier).coerceIn(0f, 1.5f)

    val isEnabled: Boolean
        get() = aperturePreset != BokehAperturePreset.OFF && effectiveBlurAmount > 0.02f
}
