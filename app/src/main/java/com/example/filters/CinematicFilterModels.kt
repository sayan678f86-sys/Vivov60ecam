package com.example.filters

import org.json.JSONArray
import org.json.JSONObject

data class ColorGradingParams(
    val intensity: Float = 1.0f,        // 0..1
    val contrast: Float = 0.0f,         // -0.5..0.5
    val saturation: Float = 0.0f,       // -1.0..1.0
    val temperature: Float = 0.0f,      // -1.0 (cool) .. 1.0 (warm)
    val tint: Float = 0.0f,             // -1.0 (green) .. 1.0 (magenta)
    val highlights: Float = 0.0f,       // -0.5..0.5
    val shadows: Float = 0.0f,          // -0.5..0.5
    val fade: Float = 0.0f,             // 0.0..0.35
    val sharpness: Float = 0.0f         // 0.0..1.0
)

data class CinematicPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val description: String,
    val shadowTintR: Float = 0f,
    val shadowTintG: Float = 0f,
    val shadowTintB: Float = 0f,
    val highlightTintR: Float = 0f,
    val highlightTintG: Float = 0f,
    val highlightTintB: Float = 0f,
    val baseContrast: Float = 0f,
    val baseSaturation: Float = 0f,
    val baseTemperature: Float = 0f,
    val baseTint: Float = 0f,
    val baseHighlights: Float = 0f,
    val baseShadows: Float = 0f,
    val baseFade: Float = 0f,
    val baseSharpness: Float = 0f,
    val monochrome: Boolean = false,
    val isCustom: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("shortName", shortName)
        put("description", description)
        put("shadowTintR", shadowTintR.toDouble())
        put("shadowTintG", shadowTintG.toDouble())
        put("shadowTintB", shadowTintB.toDouble())
        put("highlightTintR", highlightTintR.toDouble())
        put("highlightTintG", highlightTintG.toDouble())
        put("highlightTintB", highlightTintB.toDouble())
        put("baseContrast", baseContrast.toDouble())
        put("baseSaturation", baseSaturation.toDouble())
        put("baseTemperature", baseTemperature.toDouble())
        put("baseTint", baseTint.toDouble())
        put("baseHighlights", baseHighlights.toDouble())
        put("baseShadows", baseShadows.toDouble())
        put("baseFade", baseFade.toDouble())
        put("baseSharpness", baseSharpness.toDouble())
        put("monochrome", monochrome)
        put("isCustom", isCustom)
    }

    companion object {
        fun fromJson(obj: JSONObject): CinematicPreset = CinematicPreset(
            id = obj.optString("id", "custom_${System.currentTimeMillis()}"),
            name = obj.optString("name", "Custom Look"),
            shortName = obj.optString("shortName", "Custom"),
            description = obj.optString("description", "User custom cinema preset"),
            shadowTintR = obj.optDouble("shadowTintR", 0.0).toFloat(),
            shadowTintG = obj.optDouble("shadowTintG", 0.0).toFloat(),
            shadowTintB = obj.optDouble("shadowTintB", 0.0).toFloat(),
            highlightTintR = obj.optDouble("highlightTintR", 0.0).toFloat(),
            highlightTintG = obj.optDouble("highlightTintG", 0.0).toFloat(),
            highlightTintB = obj.optDouble("highlightTintB", 0.0).toFloat(),
            baseContrast = obj.optDouble("baseContrast", 0.0).toFloat(),
            baseSaturation = obj.optDouble("baseSaturation", 0.0).toFloat(),
            baseTemperature = obj.optDouble("baseTemperature", 0.0).toFloat(),
            baseTint = obj.optDouble("baseTint", 0.0).toFloat(),
            baseHighlights = obj.optDouble("baseHighlights", 0.0).toFloat(),
            baseShadows = obj.optDouble("baseShadows", 0.0).toFloat(),
            baseFade = obj.optDouble("baseFade", 0.0).toFloat(),
            baseSharpness = obj.optDouble("baseSharpness", 0.0).toFloat(),
            monochrome = obj.optBoolean("monochrome", false),
            isCustom = obj.optBoolean("isCustom", true)
        )

        fun serializeList(presets: List<CinematicPreset>): String {
            val arr = JSONArray()
            presets.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun deserializeList(json: String): List<CinematicPreset> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
            }.getOrDefault(emptyList())
        }
    }
}

object BuiltInCinemaPresets {
    val NONE = CinematicPreset(
        id = "none",
        name = "Standard",
        shortName = "Off",
        description = "Clean native sensor rendering with zero color grade"
    )

    val ALL: List<CinematicPreset> = listOf(
        NONE,
        CinematicPreset(
            id = "hollywood_teal_orange",
            name = "Hollywood Teal & Orange",
            shortName = "Teal & Org",
            description = "Warm skin tones, deep teal shadows, theatrical contrast",
            shadowTintR = -0.10f,
            shadowTintG = 0.04f,
            shadowTintB = 0.13f,
            highlightTintR = 0.12f,
            highlightTintG = 0.04f,
            highlightTintB = -0.09f,
            baseContrast = 0.14f,
            baseSaturation = 0.08f,
            baseTemperature = 0.06f,
            baseHighlights = -0.04f,
            baseShadows = -0.05f,
            baseSharpness = 0.12f
        ),
        CinematicPreset(
            id = "kodak_film",
            name = "Kodak Film",
            shortName = "Kodak",
            description = "Film-inspired warmth, soft highlight roll-off, rich skin tones",
            shadowTintR = 0.04f,
            shadowTintG = 0.01f,
            shadowTintB = -0.04f,
            highlightTintR = 0.09f,
            highlightTintG = 0.05f,
            highlightTintB = -0.05f,
            baseContrast = 0.08f,
            baseSaturation = 0.05f,
            baseTemperature = 0.14f,
            baseTint = 0.03f,
            baseHighlights = -0.10f,
            baseShadows = 0.05f,
            baseFade = 0.04f
        ),
        CinematicPreset(
            id = "fuji_film",
            name = "Fuji Film",
            shortName = "Fuji",
            description = "Subtle emerald greens, clean natural contrast, classic film palette",
            shadowTintR = -0.05f,
            shadowTintG = 0.06f,
            shadowTintB = 0.03f,
            highlightTintR = 0.02f,
            highlightTintG = 0.04f,
            highlightTintB = -0.02f,
            baseContrast = 0.09f,
            baseSaturation = 0.04f,
            baseTemperature = -0.04f,
            baseTint = -0.07f,
            baseHighlights = -0.05f,
            baseShadows = 0.02f,
            baseFade = 0.02f
        ),
        CinematicPreset(
            id = "cinematic_gold",
            name = "Cinematic Gold",
            shortName = "Gold",
            description = "Golden highlights, warm shadows, rich sunlit atmosphere",
            shadowTintR = 0.06f,
            shadowTintG = 0.02f,
            shadowTintB = -0.06f,
            highlightTintR = 0.14f,
            highlightTintG = 0.09f,
            highlightTintB = -0.10f,
            baseContrast = 0.10f,
            baseSaturation = 0.10f,
            baseTemperature = 0.22f,
            baseHighlights = 0.04f,
            baseShadows = 0.04f
        ),
        CinematicPreset(
            id = "moody_blue",
            name = "Moody Blue",
            shortName = "Moody Blue",
            description = "Cool shadows, deep obsidian blacks, desaturated cinema tone",
            shadowTintR = -0.08f,
            shadowTintG = -0.01f,
            shadowTintB = 0.14f,
            highlightTintR = -0.02f,
            highlightTintG = 0.01f,
            highlightTintB = 0.05f,
            baseContrast = 0.16f,
            baseSaturation = -0.26f,
            baseTemperature = -0.18f,
            baseShadows = -0.10f,
            baseHighlights = -0.04f
        ),
        CinematicPreset(
            id = "vintage_film",
            name = "Vintage Film",
            shortName = "Vintage",
            description = "Soft contrast, warm amber cast, lifted matte film fade",
            shadowTintR = 0.06f,
            shadowTintG = 0.03f,
            shadowTintB = -0.04f,
            highlightTintR = 0.10f,
            highlightTintG = 0.06f,
            highlightTintB = -0.06f,
            baseContrast = -0.08f,
            baseSaturation = -0.14f,
            baseTemperature = 0.16f,
            baseHighlights = -0.10f,
            baseShadows = 0.08f,
            baseFade = 0.12f
        ),
        CinematicPreset(
            id = "hollywood_night",
            name = "Hollywood Night",
            shortName = "Night",
            description = "Deep midnight blue shadows, controlled neon highlights",
            shadowTintR = -0.12f,
            shadowTintG = -0.02f,
            shadowTintB = 0.18f,
            highlightTintR = 0.05f,
            highlightTintG = 0.03f,
            highlightTintB = -0.02f,
            baseContrast = 0.18f,
            baseSaturation = -0.10f,
            baseTemperature = -0.16f,
            baseHighlights = -0.12f,
            baseShadows = -0.08f,
            baseSharpness = 0.10f
        ),
        CinematicPreset(
            id = "natural_pro",
            name = "Natural Pro",
            shortName = "Natural",
            description = "Realistic colorimetry, accurate skin tones, gentle roll-off",
            baseContrast = 0.03f,
            baseSaturation = 0.02f,
            baseHighlights = -0.04f,
            baseShadows = 0.03f,
            baseSharpness = 0.06f
        ),
        CinematicPreset(
            id = "wedding_cinema",
            name = "Wedding Cinema",
            shortName = "Wedding",
            description = "Luminous soft highlights, flattering warm skin tones",
            shadowTintR = 0.03f,
            shadowTintG = 0.02f,
            shadowTintB = 0.01f,
            highlightTintR = 0.08f,
            highlightTintG = 0.05f,
            highlightTintB = -0.02f,
            baseContrast = -0.03f,
            baseSaturation = 0.04f,
            baseTemperature = 0.08f,
            baseTint = 0.04f,
            baseHighlights = 0.05f,
            baseShadows = 0.09f,
            baseFade = 0.05f
        ),
        CinematicPreset(
            id = "bw_cinema",
            name = "Black & White Cinema",
            shortName = "B&W Cine",
            description = "Silver-halide monochrome, rich blacks, sculptural highlights",
            baseContrast = 0.22f,
            baseSaturation = -1.0f,
            baseHighlights = -0.04f,
            baseShadows = -0.06f,
            baseSharpness = 0.15f,
            monochrome = true
        )
    )
}

data class LogProfileConfig(
    val isLogEnabled: Boolean = false,
    val isMonitoringLutEnabled: Boolean = true, // Preview Rec.709 LUT while recording Flat/Log-Style
    val isNativeSensorLog: Boolean = false
) {
    val profileBadge: String
        get() = when {
            !isLogEnabled -> "REC.709"
            isNativeSensorLog -> "SENSOR LOG"
            else -> "FLAT LOG-STYLE"
        }
}
