package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class TvUiHelpersTest {

    @Test
    fun `clampTvAmbientColor darkens pure white into safe living-room contrast range`() {
        val clamped = clampTvAmbientColor(0xFFFFFFFF.toInt())
        val alpha = (clamped ushr 24) and 0xFF
        val l = relativeLightness(clamped)
        assertThat(alpha).isEqualTo(0xFF)
        assertThat(l).isAtMost(0.36f)
        assertThat(l).isAtLeast(0.12f)
    }

    @Test
    fun `clampTvAmbientColor darkens bright neon artwork colors`() {
        val neonYellow = 0xFFFFFF00.toInt()
        val neonCyan = 0xFF00FFFF.toInt()
        listOf(neonYellow, neonCyan).forEach { input ->
            val clamped = clampTvAmbientColor(input)
            val alpha = (clamped ushr 24) and 0xFF
            val l = relativeLightness(clamped)
            assertThat(alpha).isEqualTo(0xFF)
            assertThat(l).isAtMost(0.36f)
            assertThat(l).isAtLeast(0.12f)
        }
    }

    @Test
    fun `clampTvAmbientColor falls back to Sonovo wine for black or transparent inputs`() {
        assertThat(clampTvAmbientColor(0xFF000000.toInt())).isEqualTo(TV_DEFAULT_AMBIENT_ARGB)
        assertThat(clampTvAmbientColor(0xFF0A0A0A.toInt())).isEqualTo(TV_DEFAULT_AMBIENT_ARGB)
        assertThat(clampTvAmbientColor(0x00123456)).isEqualTo(TV_DEFAULT_AMBIENT_ARGB)
        assertThat(clampTvAmbientColor(0x40FFFFFF)).isEqualTo(TV_DEFAULT_AMBIENT_ARGB)
    }

    @Test
    fun `clampTvAmbientColor keeps rich dark tones within safe bounds`() {
        val deepBlue = 0xFF1E40AF.toInt()
        val clamped = clampTvAmbientColor(deepBlue)
        val alpha = (clamped ushr 24) and 0xFF
        val l = relativeLightness(clamped)
        assertThat(alpha).isEqualTo(0xFF)
        assertThat(l).isAtLeast(0.12f)
        assertThat(l).isAtMost(0.36f)
    }

    @Test
    fun `tvTime formats zero negative sub-minute minutes and hours`() {
        assertThat(tvTime(-5_000L)).isEqualTo("0:00")
        assertThat(tvTime(0L)).isEqualTo("0:00")
        assertThat(tvTime(45_000L)).isEqualTo("0:45")
        assertThat(tvTime(195_000L)).isEqualTo("3:15")
        assertThat(tvTime(3_661_000L)).isEqualTo("1:01:01")
    }

    private fun relativeLightness(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return (max(r, max(g, b)) + min(r, min(g, b))) * 0.5f
    }
}
