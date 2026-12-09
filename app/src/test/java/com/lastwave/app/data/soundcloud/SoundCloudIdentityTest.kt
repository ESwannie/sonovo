package com.lastwave.app.data.soundcloud

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.distinctSongs
import com.lastwave.app.data.generate.isSoundCloudTrack
import com.lastwave.app.data.generate.isSoundCloudUrl
import com.lastwave.app.data.generate.parseSoundCloudTrackId
import com.lastwave.app.data.generate.sameSongAs
import com.lastwave.app.data.generate.soundCloudTrackIdOrNull
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.playback.isSoundCloudTrack as isPlayableSoundCloudTrack
import com.lastwave.app.playback.soundCloudTrackIdOrNull as playableSoundCloudTrackIdOrNull
import com.lastwave.app.playback.toPlayableTrack
import org.junit.Test

class SoundCloudIdentityTest {

    @Test
    fun `track converts to PlayableTrack with sc prefix, null playbackUrl, and upgraded artwork`() {
        val track = SoundCloudTrack(
            id = 123456789L,
            title = "Midnight Flip",
            artist = "DJ Example",
            artworkUrl = "https://i1.sndcdn.com/artworks-abc-large.jpg",
            permalinkUrl = "https://soundcloud.com/djexample/midnight-flip",
            durationMs = 215_000L,
            isPreview = false,
            transcodings = emptyList(),
        )

        val playable = track.toPlayableTrack()
        assertThat(playable.videoId).isEqualTo("sc:123456789")
        assertThat(playable.internalTrackId).isEqualTo("sc:123456789")
        assertThat(playable.playbackUrl).isNull()
        assertThat(playable.isLocalTrack()).isFalse()
        assertThat(playable.isPlayableSoundCloudTrack()).isTrue()
        assertThat(playable.playableSoundCloudTrackIdOrNull()).isEqualTo(123456789L)
        assertThat(playable.artworkUrl).isEqualTo("https://i1.sndcdn.com/artworks-abc-t500x500.jpg")
        assertThat(playable.durationMs).isEqualTo(215_000L)
    }

    @Test
    fun `track round-trips through GeneratedTrack without losing sc identity`() {
        val track = SoundCloudTrack(
            id = 42L,
            title = "Test",
            artist = "Artist",
            artworkUrl = "https://i1.sndcdn.com/artworks-xyz-large.png",
            permalinkUrl = "https://soundcloud.com/artist/test",
            durationMs = 120_000L,
        )

        val generated = track.toGeneratedTrack()
        assertThat(generated.url).isEqualTo("sc:42")
        assertThat(generated.isSoundCloudTrack()).isTrue()
        assertThat(generated.soundCloudTrackIdOrNull()).isEqualTo(42L)

        val backToPlayable = generated.toPlayableTrack()
        assertThat(backToPlayable.videoId).isEqualTo("sc:42")
        assertThat(backToPlayable.playbackUrl).isNull()
        assertThat(backToPlayable.isLocalTrack()).isFalse()
    }

    @Test
    fun `isSoundCloudUrl and parseSoundCloudTrackId distinguish SoundCloud from YouTube and local paths`() {
        assertThat(isSoundCloudUrl("https://soundcloud.com/artist/track")).isTrue()
        assertThat(isSoundCloudUrl("https://m.soundcloud.com/artist/track")).isTrue()
        assertThat(isSoundCloudUrl("https://on.soundcloud.com/abc123")).isTrue()
        assertThat(isSoundCloudUrl("sc:987654")).isTrue()
        assertThat(isSoundCloudUrl("https://music.youtube.com/watch?v=dQw4w9WgXcQ")).isFalse()
        assertThat(isSoundCloudUrl("/storage/emulated/0/Music/song.flac")).isFalse()

        assertThat(parseSoundCloudTrackId("sc:987654")).isEqualTo(987654L)
        assertThat(parseSoundCloudTrackId("dQw4w9WgXcQ")).isNull()
        assertThat(PlayableTrack(title = "YT", artist = "A", videoId = "dQw4w9WgXcQ").playableSoundCloudTrackIdOrNull()).isNull()
    }

    @Test
    fun `sameSongAs and distinctSongs deduplicate SoundCloud tracks by id`() {
        val a = GeneratedTrack(name = "Song (Original)", artist = "DJ", url = "sc:777")
        val b = GeneratedTrack(name = "Song", artist = "DJ", url = "sc:777")
        assertThat(a.sameSongAs(b)).isTrue()
        assertThat(listOf(a, b).distinctSongs()).hasSize(1)
    }

    @Test
    fun `connection reflects connected state only when token and userId are valid`() {
        assertThat(SoundCloudConnection.DISCONNECTED.isConnected).isFalse()
        assertThat(
            SoundCloudConnection(oauthToken = "2-12345-abc", userId = 0L, username = "u").isConnected
        ).isFalse()
        assertThat(
            SoundCloudConnection(oauthToken = "2-12345-abc", userId = 99L, username = "u").isConnected
        ).isTrue()
    }

    @Test
    fun `extractOAuthToken accepts bare token or cookie header`() {
        assertThat(extractSoundCloudOAuthToken("2-298423-12345678-AbCdEf")).isEqualTo("2-298423-12345678-AbCdEf")
        assertThat(
            extractSoundCloudOAuthToken("sc_anonymous_id=123; oauth_token=2-298423-999-XyZ; foo=bar")
        ).isEqualTo("2-298423-999-XyZ")
        assertThat(extractSoundCloudOAuthToken("   ")).isNull()
    }
}
