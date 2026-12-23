package com.lastwave.app.widget.wave

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.lastwave.app.R
import com.lastwave.app.data.playlist.LIKED_SONGS_TITLE
import com.lastwave.app.ui.navigation.Screen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The solid Sonovo cards. Their colours live in the layouts as day/night resources, so the
 * launcher switches them with the phone's theme; the code only fills in text and state.
 */
internal object WaveWidgetCards {
    /** Null for the older artwork-coloured widgets, which [WaveWidgetViews] draws. */
    fun build(
        context: Context, widgetId: Int, kind: WaveWidgetKind, state: WaveWidgetState,
        art: WaveWidgetArt.Result, extras: WaveWidgetExtras,
    ): RemoteViews? {
        val bind: Card.() -> Unit = when (kind) {
            WaveWidgetKind.QUEUE -> { { queue(art) } }
            WaveWidgetKind.MIXES -> { { mixes() } }
            WaveWidgetKind.LYRICS -> { { lyrics(extras.lyrics) } }
            WaveWidgetKind.SLEEP -> { { sleep() } }
            WaveWidgetKind.PODCAST -> { { podcast(art) } }
            WaveWidgetKind.STATS -> { { stats(extras.stats) } }
            WaveWidgetKind.RELEASES -> { { releases(extras.releases) } }
            else -> return null
        }
        val views = RemoteViews(context.packageName, kind.layoutRes)
        views.setOnClickPendingIntent(R.id.wave_widget_root, WaveWidgetActions.openPending(context, widgetId))
        Card(context, widgetId, state, views).bind()
        return views
    }

    private class Card(
        val context: Context, val widgetId: Int, val state: WaveWidgetState, val views: RemoteViews,
    ) {
        fun text(id: Int, value: CharSequence) = views.setTextViewText(id, value)
        fun string(id: Int, vararg args: Any): String = context.getString(id, *args)
        fun show(id: Int, visible: Boolean) =
            views.setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)
        fun click(id: Int, action: String, target: String? = null) =
            views.setOnClickPendingIntent(id, WaveWidgetActions.pending(context, widgetId, action, target))
        fun describe(id: Int, value: String) = views.setCharSequence(id, "setContentDescription", value)

        fun playButton(playing: Boolean) {
            views.setImageViewResource(R.id.wave_play_icon,
                if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            describe(R.id.wave_play, string(if (playing) R.string.wave_widget_pause else R.string.wave_widget_play))
        }

        fun cover(id: Int, bitmap: android.graphics.Bitmap?) =
            if (bitmap != null) views.setImageViewBitmap(id, WaveWidgetGraphics.rounded(bitmap))
            else views.setImageViewResource(id, R.drawable.sonovo_widget_art_empty)
    }

    private fun Card.queue(art: WaveWidgetArt.Result) {
        cover(R.id.wave_art, art.art.takeIf { state.hasTrack })
        text(R.id.wave_title, if (state.hasTrack) state.title else string(R.string.wave_widget_nothing_playing))
        text(R.id.wave_artist, if (state.hasTrack) state.artist else string(R.string.wave_widget_tap_to_open))
        playButton(state.isPlaying)
        click(R.id.wave_previous, WaveWidgetActions.ACTION_PREVIOUS)
        click(R.id.wave_play, WaveWidgetActions.ACTION_TOGGLE)
        click(R.id.wave_next, WaveWidgetActions.ACTION_NEXT)
        views.setRemoteAdapter(R.id.wave_queue_list,
            Intent(context, WaveQueueService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .apply { data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME)) })
        views.setEmptyView(R.id.wave_queue_list, R.id.wave_queue_empty)
        views.setPendingIntentTemplate(R.id.wave_queue_list, WaveWidgetActions.jumpTemplate(context, widgetId))
    }

    private val MIX_IDS = listOf(
        WaveWidgetActions.PLAYLIST_LIKED, WaveWidgetActions.PLAYLIST_RECENT,
        WaveWidgetActions.PLAYLIST_MOST_PLAYED, WaveWidgetActions.PLAYLIST_RADIO,
    )
    private val MIX_NAMES = intArrayOf(R.string.wave_widget_playlist_liked, R.string.wave_widget_playlist_recent,
        R.string.wave_widget_playlist_most_played, R.string.wave_widget_radio)
    private val MIXES = intArrayOf(R.id.wave_mix_1, R.id.wave_mix_2, R.id.wave_mix_3, R.id.wave_mix_4)
    private val MIX_TILES = intArrayOf(R.id.wave_mix_tile_1, R.id.wave_mix_tile_2, R.id.wave_mix_tile_3, R.id.wave_mix_tile_4)
    private val MIX_ICONS = intArrayOf(R.id.wave_mix_icon_1, R.id.wave_mix_icon_2, R.id.wave_mix_icon_3, R.id.wave_mix_icon_4)
    private val MIX_ACTIVE = intArrayOf(R.id.wave_mix_active_1, R.id.wave_mix_active_2, R.id.wave_mix_active_3, R.id.wave_mix_active_4)

    private fun Card.mixes() {
        text(R.id.wave_title, when {
            !state.hasTrack -> string(R.string.wave_widget_play_something)
            state.isPlaying -> string(R.string.wave_widget_playing_title, state.title)
            else -> string(R.string.wave_widget_paused_title, state.title)
        })
        val current = when (state.sourceLabel.takeIf { state.hasTrack }) {
            LIKED_SONGS_TITLE -> 0
            WaveWidgetActions.LABEL_RECENT -> 1
            WaveWidgetActions.LABEL_MOST_PLAYED -> 2
            WaveWidgetActions.LABEL_RADIO -> 3
            else -> -1
        }
        MIXES.forEachIndexed { index, tile ->
            val active = index == current
            show(MIX_ICONS[index], !active)
            show(MIX_ACTIVE[index], active)
            views.setInt(MIX_TILES[index], "setBackgroundResource",
                if (active) R.drawable.sonovo_widget_tile_on else R.drawable.sonovo_widget_tile)
            views.setImageViewResource(MIX_ACTIVE[index],
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            // Tapping the mix that is on pauses or resumes it instead of starting it over.
            if (active) click(tile, WaveWidgetActions.ACTION_TOGGLE)
            else click(tile, WaveWidgetActions.ACTION_PLAYLIST, MIX_IDS[index])
            val action = if (active && state.isPlaying) R.string.wave_widget_pause else R.string.wave_widget_play
            describe(tile, "${string(action)} ${string(MIX_NAMES[index])}")
        }
    }

    private fun Card.lyrics(lyrics: WaveLyrics?) {
        // Lines only arrive while the player runs; a leftover song from yesterday has none to show.
        val active = state.hasTrack && WaveWidgetUpdater.isPlaybackServiceActive
        show(R.id.wave_content, active)
        show(R.id.wave_empty, !active)
        if (!active) return
        views.setOnClickPendingIntent(R.id.wave_widget_root,
            WaveWidgetActions.openPending(context, widgetId, lyrics = true))
        text(R.id.wave_title, listOf(state.title, state.artist).filter(String::isNotBlank).joinToString(" · "))
        val lines = lyrics?.takeIf { it.trackId == state.trackId }?.lines
        val index = lyricIndexAt(lines.orEmpty(), state.positionAt())
        text(R.id.wave_lyric_previous, lines?.getOrNull(index - 1)?.text.orEmpty())
        text(R.id.wave_lyric_current, when {
            lines == null -> string(R.string.wave_widget_lyrics_loading)
            lines.isEmpty() -> string(R.string.wave_widget_lyrics_none)
            else -> lines.getOrNull(index)?.text?.takeIf(String::isNotBlank) ?: "♪"
        })
        text(R.id.wave_lyric_next, lines?.getOrNull(index + 1)?.text.orEmpty())
        views.setProgressBar(R.id.wave_progress, 1000, (state.progressAt() * 1000).toInt(), false)
    }

    private fun Card.sleep() {
        val running = state.sleepDeadlineMs > SystemClock.elapsedRealtime()
        val ready = state.isPlaying
        show(R.id.wave_sleep_clock, running)
        show(R.id.wave_sleep_running, running)
        show(R.id.wave_sleep_off, !running)
        show(R.id.wave_sleep_start, !running && ready)
        show(R.id.wave_sleep_unavailable, !running && !ready)
        // The launcher counts down by itself, so no per-second updates are needed.
        views.setChronometerCountDown(R.id.wave_sleep_clock, true)
        views.setChronometer(R.id.wave_sleep_clock, state.sleepDeadlineMs, null, running)
        text(R.id.wave_sleep_hint, string(when {
            running -> R.string.wave_widget_sleep_until
            ready -> R.string.wave_widget_sleep_after
            else -> R.string.wave_widget_sleep_no_music
        }))
        click(R.id.wave_sleep_more, WaveWidgetActions.ACTION_SLEEP, "+15")
        click(R.id.wave_sleep_stop, WaveWidgetActions.ACTION_SLEEP, "0")
        listOf(R.id.wave_sleep_15 to "15", R.id.wave_sleep_30 to "30", R.id.wave_sleep_60 to "60").forEach { (id, minutes) ->
            click(id, WaveWidgetActions.ACTION_SLEEP, minutes)
        }
    }

    private fun Card.podcast(art: WaveWidgetArt.Result) {
        val podcast = state.podcastAt()
        show(R.id.wave_podcast_controls, podcast != null)
        show(R.id.wave_progress, podcast != null)
        cover(R.id.wave_art, podcast?.let { art.recentArt[it.track.trackId] })
        text(R.id.wave_title, podcast?.track?.title ?: string(R.string.wave_widget_podcast_none))
        if (podcast == null) return text(R.id.wave_artist, string(R.string.wave_widget_podcast_empty))
        val playing = state.isPlaying && state.trackId == podcast.track.trackId
        val left = if (podcast.durationMs > 0L)
            string(R.string.wave_widget_podcast_left, minutesLeft(podcast)) else podcast.track.artist
        text(R.id.wave_artist, if (playing) left else string(R.string.wave_widget_podcast_paused, left))
        views.setProgressBar(R.id.wave_progress, 1000,
            if (podcast.durationMs > 0L) (podcast.positionMs * 1000 / podcast.durationMs).toInt() else 0, false)
        playButton(playing)
        click(R.id.wave_play, WaveWidgetActions.ACTION_PODCAST, "0")
        click(R.id.wave_podcast_back, WaveWidgetActions.ACTION_PODCAST, "-15000")
        click(R.id.wave_podcast_forward, WaveWidgetActions.ACTION_PODCAST, "30000")
    }

    private fun minutesLeft(podcast: WavePodcast): Int =
        ((podcast.durationMs - podcast.positionMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

    private val DAY_BARS = intArrayOf(R.id.wave_day_bar_1, R.id.wave_day_bar_2, R.id.wave_day_bar_3,
        R.id.wave_day_bar_4, R.id.wave_day_bar_5, R.id.wave_day_bar_6, R.id.wave_day_bar_7)
    private val DAY_LETTERS = intArrayOf(R.id.wave_day_1, R.id.wave_day_2, R.id.wave_day_3,
        R.id.wave_day_4, R.id.wave_day_5, R.id.wave_day_6, R.id.wave_day_7)

    private fun Card.stats(stats: WaveStats?) {
        views.setOnClickPendingIntent(R.id.wave_widget_root,
            WaveWidgetActions.routePending(context, widgetId, Screen.ListeningStats.route))
        val counts = stats?.counts ?: List(7) { 0 }
        text(R.id.wave_stats_count, counts.last().toString())
        text(R.id.wave_stats_label,
            context.resources.getQuantityString(R.plurals.wave_widget_songs_today, counts.last()))
        text(R.id.wave_artist, stats?.topArtist ?: "–")
        val most = counts.max().coerceAtLeast(1)
        val letter = SimpleDateFormat("EEEEE", Locale.getDefault())
        val weekday = SimpleDateFormat("EEEE", Locale.getDefault())
        val days = lastSevenDayStarts().map(::Date)
        counts.forEachIndexed { index, count ->
            // An empty day keeps a sliver, so the week still reads as seven days.
            views.setProgressBar(DAY_BARS[index], 100, (count * 100 / most).coerceAtLeast(3), false)
            text(DAY_LETTERS[index], letter.format(days[index]))
        }
        describe(R.id.wave_stats_bars,
            counts.indices.joinToString { "${weekday.format(days[it])} ${counts[it]}" })
    }

    private val RELEASES = intArrayOf(R.id.wave_release_1, R.id.wave_release_2, R.id.wave_release_3, R.id.wave_release_4)
    private val RELEASE_ART = intArrayOf(R.id.wave_release_art_1, R.id.wave_release_art_2, R.id.wave_release_art_3, R.id.wave_release_art_4)
    private val RELEASE_TITLES = intArrayOf(R.id.wave_release_title_1, R.id.wave_release_title_2, R.id.wave_release_title_3, R.id.wave_release_title_4)
    private val RELEASE_ARTISTS = intArrayOf(R.id.wave_release_artist_1, R.id.wave_release_artist_2, R.id.wave_release_artist_3, R.id.wave_release_artist_4)

    private fun Card.releases(releases: List<WaveRelease>) {
        views.setOnClickPendingIntent(R.id.wave_widget_root,
            WaveWidgetActions.routePending(context, widgetId, Screen.NewReleases.route))
        show(R.id.wave_content, releases.isNotEmpty())
        show(R.id.wave_empty, releases.isEmpty())
        RELEASES.forEachIndexed { index, id ->
            val release = releases.getOrNull(index)
            views.setViewVisibility(id, if (release == null) View.INVISIBLE else View.VISIBLE)
            if (release == null) return@forEachIndexed
            cover(RELEASE_ART[index], release.art)
            text(RELEASE_TITLES[index], release.title)
            text(RELEASE_ARTISTS[index], release.artist)
            views.setOnClickPendingIntent(id, WaveWidgetActions.routePending(context, widgetId,
                Screen.AlbumDetail.createRoute(release.title, release.artist, release.id)))
        }
    }
}
