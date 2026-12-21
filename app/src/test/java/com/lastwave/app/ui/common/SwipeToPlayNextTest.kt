package com.lastwave.app.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SwipeToPlayNextTest {

    @Test
    fun clampsDragToRightwardRangeOnly() {
        assertThat(SwipeToPlayNextMath.clampOffsetPx(-40f, maxOffsetPx = 120f)).isEqualTo(0f)
        assertThat(SwipeToPlayNextMath.clampOffsetPx(0f, maxOffsetPx = 120f)).isEqualTo(0f)
        assertThat(SwipeToPlayNextMath.clampOffsetPx(55f, maxOffsetPx = 120f)).isEqualTo(55f)
        assertThat(SwipeToPlayNextMath.clampOffsetPx(250f, maxOffsetPx = 120f)).isEqualTo(120f)
    }

    @Test
    fun computesNormalizedProgressAndTriggerThreshold() {
        assertThat(SwipeToPlayNextMath.progress(0f, thresholdPx = 100f)).isEqualTo(0f)
        assertThat(SwipeToPlayNextMath.progress(50f, thresholdPx = 100f)).isWithin(1e-6f).of(0.5f)
        assertThat(SwipeToPlayNextMath.progress(140f, thresholdPx = 100f)).isEqualTo(1f)

        assertThat(SwipeToPlayNextMath.shouldTrigger(99.9f, thresholdPx = 100f)).isFalse()
        assertThat(SwipeToPlayNextMath.shouldTrigger(100f, thresholdPx = 100f)).isTrue()
        assertThat(SwipeToPlayNextMath.shouldTrigger(130f, thresholdPx = 100f)).isTrue()
        assertThat(SwipeToPlayNextMath.shouldTrigger(50f, thresholdPx = 0f)).isFalse()
    }
}
