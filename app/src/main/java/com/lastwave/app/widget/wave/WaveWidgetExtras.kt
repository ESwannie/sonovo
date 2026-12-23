package com.lastwave.app.widget.wave

import android.content.Context
import android.graphics.Bitmap
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.podcast.PodcastProgressStore
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.repository.distinctListeningHistory
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Calendar

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WaveWidgetExtrasEntryPoint {
    fun localStatsRepository(): LocalStatsRepository
    fun feedRepository(): FeedRepository
    fun innerTube(): InnerTubeMusicApi
    fun sessionPreferences(): SessionPreferences
    fun settingsPreferences(): SettingsPreferences
    fun ytAuth(): YtMusicAuthManager
    fun podcastProgressStore(): PodcastProgressStore
}

internal fun waveExtrasEntryPoint(context: Context): WaveWidgetExtrasEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, WaveWidgetExtrasEntryPoint::class.java)

/** Song counts for the last seven days, oldest first; the last one is today. */
internal data class WaveStats(val counts: List<Int>, val topArtist: String?)

internal data class WaveRelease(val id: String, val title: String, val artist: String, val art: Bitmap?)

/** Timed lines of one track; an empty list means the song has none. */
internal data class WaveLyrics(val trackId: String, val lines: List<LyricLine>)

/** What the widgets show besides the player. Kept in memory: each part can be loaded again. */
internal data class WaveWidgetExtras(
    val lyrics: WaveLyrics? = null,
    val stats: WaveStats? = null,
    val releases: List<WaveRelease> = emptyList(),
)

/** Index of the line being sung, or -1 before the first one. */
internal fun lyricIndexAt(lines: List<LyricLine>, positionMs: Long): Int =
    lines.indexOfLast { it.timeMs <= positionMs }

/** Midnights of the last seven days, oldest first. Calendar steps keep clock changes right. */
internal fun lastSevenDayStarts(nowMs: Long = System.currentTimeMillis()): List<Long> =
    (6 downTo 0).map { daysAgo ->
        Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -daysAgo)
        }.timeInMillis
    }

/** [listens] are (listened-at, artist) pairs. */
internal fun waveStats(listens: List<Pair<Long, String>>, dayStarts: List<Long>): WaveStats {
    val counts = IntArray(dayStarts.size)
    listens.forEach { (at, _) ->
        val day = dayStarts.indexOfLast { it <= at }
        if (day >= 0) counts[day]++
    }
    return WaveStats(
        counts = counts.toList(),
        topArtist = listens.map { it.second }.filter(String::isNotBlank)
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
    )
}

internal suspend fun loadWaveStats(context: Context): WaveStats {
    val days = lastSevenDayStarts()
    val history = distinctListeningHistory(
        waveExtrasEntryPoint(context).localStatsRepository().loadStatsScreenData(days.first()).history,
    )
    return waveStats(history.map { it.listenedAtMillis to it.artist }, days)
}

/** The Home screen's releases (in memory, then on disk), else straight from the network. */
internal suspend fun loadWaveReleases(context: Context): List<WaveRelease> {
    val entry = waveExtrasEntryPoint(context)
    val releases = entry.cachedFeed()?.newReleases.orEmpty()
        .ifEmpty { entry.innerTube().fetchNewReleases() }
        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
        .take(4)
    val art = WaveWidgetArt.resolveRecent(
        context,
        releases.map { WaveQueueTrack(it.id, -1, it.title, it.author.orEmpty(), it.artworkUrl) },
        size = 224,
    )
    return releases.map { WaveRelease(it.id, it.title, it.author.orEmpty(), art[it.id]) }
}

internal suspend fun WaveWidgetExtrasEntryPoint.cachedFeed() = feedRepository().getCachedFeed()
    ?: feedRepository().getCachedFeed(
        sessionPreferences().session.value.username.takeIf(String::isNotBlank),
        ytAuth().awaitLoadedConnection(),
    )
