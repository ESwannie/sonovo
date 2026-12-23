package com.lastwave.app.widget.wave

import androidx.annotation.LayoutRes
import com.lastwave.app.R

enum class WaveWidgetKind(
    @LayoutRes val layoutRes: Int,
    val targetCellWidth: Int,
    val targetCellHeight: Int,
) {
    STRIP(R.layout.widget_wave_strip, 4, 1),
    GLASS(R.layout.widget_wave_glass, 2, 2),
    CIRCULAR(R.layout.widget_wave_circular, 2, 2),
    LIBRARY(R.layout.widget_wave_library, 4, 2),
    QUEUE(R.layout.widget_wave_queue, 4, 3),
    MIXES(R.layout.widget_wave_mixes, 4, 2),
    LYRICS(R.layout.widget_wave_lyrics, 4, 2),
    SLEEP(R.layout.widget_wave_sleep, 2, 2),
    PODCAST(R.layout.widget_wave_podcast, 4, 1),
    STATS(R.layout.widget_wave_stats, 4, 2),
    RELEASES(R.layout.widget_wave_releases, 4, 2),
}
