package com.lastwave.app.tv

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.soundcloud.extractSoundCloudOAuthToken
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class TvUiHelpersTest {

    // The real Home sizes in dp: 540 tall, song header ends at 176, its button sits 104 down.
    private fun homeScroll(contentY: Float, size: Float, scrolled: Float?) =
        tvScrollDistance(contentY - (scrolled ?: 0f), size, 540f, 60f, 14f, scrolled, 176f)

    @Test
    fun `coming back up to the song on Home shows all of it`() {
        assertThat(homeScroll(124f, 44f, scrolled = 150f)).isEqualTo(-150f)
        assertThat(homeScroll(200f, 54f, scrolled = 100f)).isEqualTo(-100f)
        assertThat(homeScroll(124f, 44f, scrolled = 0f)).isEqualTo(0f)
    }

    @Test
    fun `a row too low to share the screen with the song pushes it fully away`() {
        assertThat(homeScroll(318f, 240f, scrolled = 0f)).isEqualTo(176f)
        assertThat(homeScroll(600f, 200f, scrolled = 0f)).isEqualTo(274f)
    }

    @Test
    fun `rows further down scroll only as far as needed`() {
        assertThat(tvScrollDistance(300f, 200f, 540f, 60f, 8f)).isEqualTo(0f)
        assertThat(tvScrollDistance(20f, 200f, 540f, 60f, 8f)).isEqualTo(-40f)
    }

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

    @Test
    fun `overscan safe-zone margins stay compact without wide gutters`() {
        assertThat(TvOverscanHorizontal).isAtLeast(20.dp)
        assertThat(TvOverscanHorizontal).isAtMost(32.dp)
        assertThat(TvOverscanVertical).isAtLeast(14.dp)
        assertThat(TvOverscanVertical).isAtMost(24.dp)
        assertThat(TvRailExpandedWidth).isGreaterThan(TvRailCollapsedWidth)
    }

    @Test
    fun `tvMoodAccentFor is deterministic and case-insensitive`() {
        assertThat(tvMoodAccentFor("Electronic")).isEqualTo(tvMoodAccentFor("electronic"))
        assertThat(TvMoodAccentPalette).contains(tvMoodAccentFor("Chill"))
        assertThat(TvMoodAccentPalette).contains(tvMoodAccentFor("Workout"))
    }

    @Test
    fun `extractSoundCloudOAuthToken reads oauth_token from TV WebView cookies`() {
        assertThat(
            extractSoundCloudOAuthToken("sc_anonymous_id=abc; oauth_token=2-298423-123456-xyz; theme=dark"),
        ).isEqualTo("2-298423-123456-xyz")
        assertThat(extractSoundCloudOAuthToken("sc_anonymous_id=abc; theme=dark")).isNull()
    }

    private fun relativeLightness(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return (max(r, max(g, b)) + min(r, min(g, b))) * 0.5f
    }
}
