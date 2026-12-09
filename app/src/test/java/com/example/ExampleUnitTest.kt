package com.example

import com.example.cinematic.BokehAperturePreset
import com.example.cinematic.CinematicBlurConfig
import com.example.filters.BuiltInCinemaPresets
import com.example.filters.LogProfileConfig
import com.example.video.BitratePreset
import com.example.video.VideoResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun allTenCinemaPresetsPlusStandardExist() {
        assertEquals(11, BuiltInCinemaPresets.ALL.size)
        assertEquals("Standard", BuiltInCinemaPresets.ALL.first().name)
        assertEquals("Hollywood Teal & Orange", BuiltInCinemaPresets.ALL[1].name)
        assertEquals("Kodak Film", BuiltInCinemaPresets.ALL[2].name)
        assertEquals("Fuji Film", BuiltInCinemaPresets.ALL[3].name)
        assertEquals("Cinematic Gold", BuiltInCinemaPresets.ALL[4].name)
        assertEquals("Moody Blue", BuiltInCinemaPresets.ALL[5].name)
        assertEquals("Vintage Film", BuiltInCinemaPresets.ALL[6].name)
        assertEquals("Hollywood Night", BuiltInCinemaPresets.ALL[7].name)
        assertEquals("Natural Pro", BuiltInCinemaPresets.ALL[8].name)
        assertEquals("Wedding Cinema", BuiltInCinemaPresets.ALL[9].name)
        assertEquals("Black & White Cinema", BuiltInCinemaPresets.ALL[10].name)
    }

    @Test
    fun bitratePresetsMatchResolutionTargets() {
        assertEquals(12, BitratePreset.STANDARD.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(20, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(30, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(30, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.QHD_2K))
        assertEquals(40, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.QHD_2K))
        assertEquals(45, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.UHD_4K))
        assertEquals(60, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.UHD_4K))
    }

    @Test
    fun logProfileLabelsAreHonest() {
        val standard = LogProfileConfig(isLogEnabled = false)
        assertEquals("REC.709", standard.profileBadge)
        val flatGpu = LogProfileConfig(isLogEnabled = true, isNativeSensorLog = false)
        assertEquals("FLAT LOG-STYLE", flatGpu.profileBadge)
        val nativeLog = LogProfileConfig(isLogEnabled = true, isNativeSensorLog = true)
        assertEquals("SENSOR LOG", nativeLog.profileBadge)
    }

    @Test
    fun bokehAperturePresetsScaleBlurCorrectly() {
        val off = CinematicBlurConfig(aperturePreset = BokehAperturePreset.OFF)
        assertFalse(off.isEnabled)
        val f14 = CinematicBlurConfig(aperturePreset = BokehAperturePreset.F1_4)
        val f56 = CinematicBlurConfig(aperturePreset = BokehAperturePreset.F5_6)
        assertTrue(f14.isEnabled)
        assertTrue(f14.effectiveBlurAmount > f56.effectiveBlurAmount)
    }
}
