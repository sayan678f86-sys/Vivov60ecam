package com.example.filters

import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.util.Rational
import kotlin.math.ln
import kotlin.math.pow

/**
 * Physical Kelvin-to-RGGB color temperature conversion for Camera2 manual White Balance.
 */
object ColorMath {

    fun kelvinToRggb(kelvinInput: Int): RggbChannelVector {
        val temp = kelvinInput.coerceIn(2000, 10000) / 100.0

        val red = if (temp <= 66.0) {
            255.0
        } else {
            (329.698727446 * (temp - 60.0).pow(-0.1332047592)).coerceIn(0.0, 255.0)
        }

        val green = if (temp <= 66.0) {
            (99.4708025861 * ln(temp) - 161.1195681661).coerceIn(0.0, 255.0)
        } else {
            (288.1221695283 * (temp - 60.0).pow(-0.0755148492)).coerceIn(0.0, 255.0)
        }

        val blue = when {
            temp >= 66.0 -> 255.0
            temp <= 19.0 -> 0.0
            else -> (138.5177312231 * ln(temp - 10.0) - 305.0447927307).coerceIn(0.0, 255.0)
        }

        // Convert illuminant RGB to Camera2 sensor channel gain multipliers (normalized around green)
        val gNorm = (green / 255.0).coerceAtLeast(0.15)
        val rGain = ((red / 255.0) / gNorm).toFloat().coerceIn(0.6f, 3.2f)
        val bGain = ((blue / 255.0) / gNorm).toFloat().coerceIn(0.6f, 3.2f)
        return RggbChannelVector(rGain, 1.0f, 1.0f, bGain)
    }

    val identityColorTransform: ColorSpaceTransform by lazy {
        ColorSpaceTransform(
            arrayOf(
                Rational(1, 1), Rational(0, 1), Rational(0, 1),
                Rational(0, 1), Rational(1, 1), Rational(0, 1),
                Rational(0, 1), Rational(0, 1), Rational(1, 1)
            )
        )
    }
}
