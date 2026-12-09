package com.lastwave.app.playback

import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.soundcloud.SOUNDCLOUD_ID_PREFIX

internal fun PlayableTrack.toGeneratedTrack() = GeneratedTrack(
    name = title,
    artist = artist,
    artworkUrl = artworkUrl,
    album = album,
    trackNumber = trackNumber,
    durationMs = durationMs,
    // Pure device-local files (no videoId) keep their storage path/URI;
    // SoundCloud tracks keep their sc:<id> identity; YouTube tracks use watch?v=.
    url = when {
        soundCloudTrackIdOrNull() != null -> "$SOUNDCLOUD_ID_PREFIX${soundCloudTrackIdOrNull()}"
        videoId.isNullOrBlank() -> LocalAudioFormats.importedPathOrNull(playbackUrl).orEmpty()
        else -> LocalAudioFormats.importedPathOrNull(playbackUrl)
            ?: "https://music.youtube.com/watch?v=$videoId"
    },
)
