package com.lastwave.app.playback.cast

import com.google.android.gms.cast.MediaStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CastPlaybackStatusTest {
    @Test
    fun finishedWithClearedMediaInfoStillAdvancesToNextTrack() {
        // Default Media Receiver / Android TV drops mediaInfo on IDLE_REASON_FINISHED.
        val action = evaluateCastStatus(
            loading = false,
            expectedContentId = "http://192.168.1.5:12345/track-1",
            reportedContentId = null,
            playerState = MediaStatus.PLAYER_STATE_IDLE,
            idleReason = MediaStatus.IDLE_REASON_FINISHED,
        )
        assertThat(action).isEqualTo(CastStatusAction.TRACK_ENDED)
    }

    @Test
    fun errorWithClearedMediaInfoStillSurfacesError() {
        val action = evaluateCastStatus(
            loading = false,
            expectedContentId = "http://192.168.1.5:12345/track-1",
            reportedContentId = null,
            playerState = MediaStatus.PLAYER_STATE_IDLE,
            idleReason = MediaStatus.IDLE_REASON_ERROR,
        )
        assertThat(action).isEqualTo(CastStatusAction.PLAYBACK_ERROR)
    }

    @Test
    fun ignoresIdleWhileLoadingOrForDifferentTrack() {
        assertThat(
            evaluateCastStatus(
                loading = true,
                expectedContentId = "http://192.168.1.5:12345/track-2",
                reportedContentId = null,
                playerState = MediaStatus.PLAYER_STATE_IDLE,
                idleReason = MediaStatus.IDLE_REASON_FINISHED,
            ),
        ).isEqualTo(CastStatusAction.IGNORE)

        assertThat(
            evaluateCastStatus(
                loading = false,
                expectedContentId = "http://192.168.1.5:12345/track-2",
                reportedContentId = "http://192.168.1.5:12345/track-1",
                playerState = MediaStatus.PLAYER_STATE_IDLE,
                idleReason = MediaStatus.IDLE_REASON_FINISHED,
            ),
        ).isEqualTo(CastStatusAction.IGNORE)
    }

    @Test
    fun updatesStateOnlyWhenPlayingMatchesExpectedTrack() {
        assertThat(
            evaluateCastStatus(
                loading = false,
                expectedContentId = "http://192.168.1.5:12345/track-1",
                reportedContentId = "http://192.168.1.5:12345/track-1",
                playerState = MediaStatus.PLAYER_STATE_PLAYING,
                idleReason = MediaStatus.IDLE_REASON_NONE,
            ),
        ).isEqualTo(CastStatusAction.UPDATE_ONLY)

        assertThat(
            evaluateCastStatus(
                loading = false,
                expectedContentId = "http://192.168.1.5:12345/track-1",
                reportedContentId = null,
                playerState = MediaStatus.PLAYER_STATE_PLAYING,
                idleReason = MediaStatus.IDLE_REASON_NONE,
            ),
        ).isEqualTo(CastStatusAction.IGNORE)
    }
}
