package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormatTimeTest {

    @Test
    fun formatsUnderOneHourAsMinutesAndSeconds() {
        assertThat(formatTime(-5_000L)).isEqualTo("0:00")
        assertThat(formatTime(0L)).isEqualTo("0:00")
        assertThat(formatTime(59_000L)).isEqualTo("0:59")
        assertThat(formatTime(60_000L)).isEqualTo("1:00")
        assertThat(formatTime(3_599_000L)).isEqualTo("59:59")
    }

    @Test
    fun formatsOneHourAndAboveAsHoursMinutesSeconds() {
        assertThat(formatTime(3_600_000L)).isEqualTo("1:00:00")
        assertThat(formatTime(3_661_000L)).isEqualTo("1:01:01")
        assertThat(formatTime(7_320_757L)).isEqualTo("2:02:00")
        assertThat(formatTime(7_833_384L)).isEqualTo("2:10:33")
    }
}
