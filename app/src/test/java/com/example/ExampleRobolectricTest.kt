package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.devicecapabilities.DeviceCapabilityScanner
import com.example.filters.BuiltInCinemaPresets
import com.example.filters.CinematicPreset
import com.example.filters.ColorMath
import com.example.video.BitratePreset
import com.example.video.VideoResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches V60 Cinema Pro`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("V60 Cinema Pro", context.getString(R.string.app_name))
    }

    @Test
    fun `all 10 cinematic color presets plus standard are registered and serializable`() {
        // 1 Standard + 10 Cinema Presets = 11 total
        assertEquals(11, BuiltInCinemaPresets.ALL.size)
        val json = CinematicPreset.serializeList(BuiltInCinemaPresets.ALL)
        val restored = CinematicPreset.deserializeList(json)
        assertEquals(BuiltInCinemaPresets.ALL.size, restored.size)
        assertEquals("Hollywood Teal & Orange", restored[1].name)
        assertEquals("Black & White Cinema", restored.last().name)
    }

    @Test
    fun `bitrate presets match specification targets`() {
        assertEquals(12, BitratePreset.STANDARD.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(20, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(30, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.FHD_1080P))
        assertEquals(30, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.QHD_2K))
        assertEquals(40, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.QHD_2K))
        assertEquals(45, BitratePreset.HIGH.targetBitrateMbps(VideoResolution.UHD_4K))
        assertEquals(60, BitratePreset.PROFESSIONAL.targetBitrateMbps(VideoResolution.UHD_4K))
    }

    @Test
    fun `kelvin to rggb produces valid warm and cool gains`() {
        val warm = ColorMath.kelvinToRggb(2800)
        val cool = ColorMath.kelvinToRggb(6500)
        assertTrue(warm.red > warm.blue)
        assertTrue(cool.blue >= warm.blue)
    }

    @Test
    fun `device capability scanner runs cleanly without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report = DeviceCapabilityScanner(context).scan()
        assertNotNull(report)
        assertTrue(report.featureItems.isNotEmpty())
    }
}
