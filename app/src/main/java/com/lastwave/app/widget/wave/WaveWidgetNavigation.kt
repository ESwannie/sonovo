package com.lastwave.app.widget.wave

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Cold-start-safe one-shot bridge from a widget tap to the Compose player host. */
object WaveWidgetNavigation {
    const val ACTION_OPEN_NOW_PLAYING = "com.lastwave.app.action.OPEN_NOW_PLAYING"
    const val ACTION_OPEN_ROUTE = "com.lastwave.app.action.OPEN_WIDGET_ROUTE"
    const val EXTRA_LYRICS = "wave_open_lyrics"
    const val EXTRA_ROUTE = "wave_route"

    /** True when the latest request came from the lyrics widget. */
    @Volatile
    var openLyrics = false
        private set

    private val sequence = AtomicLong()
    private val consumed = AtomicLong()
    private val _requests = MutableStateFlow(0L)
    val requests = _requests.asStateFlow()

    fun requestOpen(lyrics: Boolean = false) {
        openLyrics = lyrics
        _requests.value = sequence.incrementAndGet()
    }

    fun consume(requestId: Long): Boolean {
        if (requestId <= 0L) return false
        while (true) {
            val previous = consumed.get()
            if (requestId <= previous) return false
            if (consumed.compareAndSet(previous, requestId)) return true
        }
    }
}
