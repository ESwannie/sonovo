package com.lastwave.app.widget.wave

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WaveWidgetExtrasTest {
    @Test
    fun lyricIndex_followsTheSungLine() {
        val lines = listOf(LyricLine(1_000L, text = "one"), LyricLine(5_000L, text = "two"))

        assertThat(listOf(0L, 1_000L, 4_999L, 5_000L, 90_000L).map { lyricIndexAt(lines, it) })
            .containsExactly(-1, 0, 0, 1, 1).inOrder()
        assertThat(lyricIndexAt(emptyList(), 1_000L)).isEqualTo(-1)
    }

    @Test
    fun stats_countEachDayAndIgnoreOlderListens() {
        val days = lastSevenDayStarts()
        val stats = waveStats(
            listOf(days[6] to "Arc", days[6] + 1 to "Lumen", days[5] to "Lumen", days[0] - 1 to "Old"),
            days,
        )

        assertThat(days).isInStrictOrder()
        assertThat(stats.counts).containsExactly(0, 0, 0, 0, 0, 1, 2).inOrder()
        assertThat(stats.topArtist).isEqualTo("Lumen")
        assertThat(waveStats(emptyList(), days).topArtist).isNull()
    }

    @Test
    fun position_followsPlaybackSpeed() {
        val state = WaveWidgetState(positionMs = 1_000L, durationMs = 100_000L, isPlaying = true,
            updatedAtEpochMs = 10_000L, speed = 1.5f)

        assertThat(state.positionAt(nowEpochMs = 12_000L)).isEqualTo(4_000L)
        assertThat(state.copy(isPlaying = false).positionAt(nowEpochMs = 12_000L)).isEqualTo(1_000L)
    }

    @Test
    fun podcast_keepsLivePositionAndDropsAFinishedEpisode() {
        val episode = PlayableTrack("Episode", "Show", videoId = "pod", showId = "show",
            mediaType = MediaType.PODCAST_EPISODE)
        val state = WaveWidgetState.fromPlayer(
            MusicPlayerState(current = episode, queue = listOf(episode), currentIndex = 0,
                isPlaying = true, positionMs = 60_000L, durationMs = 600_000L),
            isLiked = false, nowEpochMs = 1_000L,
        )

        val live = requireNotNull(state.podcastAt(nowEpochMs = 11_000L))
        assertThat(live.positionMs).isEqualTo(70_000L)
        assertThat(live.showId).isEqualTo("show")
        assertThat(state.podcastAt(nowEpochMs = 581_000L)).isNull()
        // A song that plays afterwards must not move the saved episode.
        assertThat(WaveWidgetState(trackId = "video:song", positionMs = 5L, podcast = live)
            .podcastAt()?.positionMs).isEqualTo(70_000L)
    }

    @Test
    fun sleepAndPodcastActions_carryTheirTarget() = runTest {
        val calls = mutableListOf<String>()
        val executor = WaveActionExecutor(object : WaveActionTarget {
            override fun hasRestoredSession() = true
            override fun restoreSession() = Unit
            override suspend fun toggle() = Unit
            override suspend fun next() = Unit
            override suspend fun previous() = Unit
            override suspend fun like() = Unit
            override suspend fun shuffle() = Unit
            override suspend fun repeat() = Unit
            override suspend fun jump(queueIndex: Int) = Unit
            override suspend fun playlist(id: String) = Unit
            override suspend fun sleep(minutes: String) { calls += "sleep:$minutes" }
            override suspend fun podcast(skipMs: Long) { calls += "podcast:$skipMs" }
        })

        executor.execute(WaveActionRequest(WaveWidgetActions.ACTION_SLEEP, "+15"))
        executor.execute(WaveActionRequest(WaveWidgetActions.ACTION_PODCAST, "-15000"))

        assertThat(calls).containsExactly("sleep:+15", "podcast:-15000").inOrder()
    }
}
