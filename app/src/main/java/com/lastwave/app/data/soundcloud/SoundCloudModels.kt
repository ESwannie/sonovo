package com.lastwave.app.data.soundcloud

import androidx.compose.runtime.Immutable
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.playback.PlayableTrack
import java.io.IOException

const val SOUNDCLOUD_ID_PREFIX = "sc:"
const val SOUNDCLOUD_USER_PREFIX = "sc_user:"

fun parseSoundCloudUserId(raw: String?): Long? {
    val trimmed = raw?.trim().orEmpty()
    if (!trimmed.startsWith(SOUNDCLOUD_USER_PREFIX)) return null
    return trimmed.removePrefix(SOUNDCLOUD_USER_PREFIX).toLongOrNull()?.takeIf { it > 0L }
}

@Immutable
data class SoundCloudConnection(
    val oauthToken: String = "",
    val userId: Long = 0L,
    val username: String = "",
    val permalinkUrl: String? = null,
    val avatarUrl: String? = null,
    val connectedAtMillis: Long = 0L,
) {
    val isConnected: Boolean
        get() = oauthToken.isNotBlank() && userId > 0L

    companion object {
        val DISCONNECTED = SoundCloudConnection()
    }
}

@Immutable
data class SoundCloudTranscoding(
    val url: String,
    val preset: String,
    val protocol: String,
    val mimeType: String,
    val quality: String = "sq",
    val snipped: Boolean = false,
)

@Immutable
data class SoundCloudTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val artistId: Long = 0L,
    val artworkUrl: String? = null,
    val permalinkUrl: String = "",
    val durationMs: Long = 0L,
    val isPreview: Boolean = false,
    val trackAuthorization: String? = null,
    val transcodings: List<SoundCloudTranscoding> = emptyList(),
) {
    val highResArtworkUrl: String?
        get() = upgradeSoundCloudArtwork(artworkUrl)

    fun toPlayableTrack(): PlayableTrack = PlayableTrack(
        title = title,
        artist = artist,
        album = if (isPreview) "SoundCloud · Preview" else "SoundCloud",
        artworkUrl = highResArtworkUrl,
        videoId = "$SOUNDCLOUD_ID_PREFIX$id",
        internalTrackId = "$SOUNDCLOUD_ID_PREFIX$id",
        playbackUrl = null,
        durationMs = durationMs.takeIf { it > 0L },
    )

    fun toGeneratedTrack(): GeneratedTrack = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = highResArtworkUrl,
        url = "$SOUNDCLOUD_ID_PREFIX$id",
        durationMs = durationMs.takeIf { it > 0L },
    )
}

@Immutable
data class SoundCloudPlaylist(
    val id: Long,
    val title: String,
    val creator: String,
    val artworkUrl: String? = null,
    val permalinkUrl: String = "",
    val trackCount: Int = 0,
    val tracks: List<SoundCloudTrack> = emptyList(),
) {
    val highResArtworkUrl: String?
        get() = upgradeSoundCloudArtwork(artworkUrl) ?: tracks.firstOrNull()?.highResArtworkUrl
}

@Immutable
data class SoundCloudUser(
    val id: Long,
    val username: String,
    val fullName: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val description: String? = null,
    val followersCount: Int = 0,
    val trackCount: Int = 0,
    val playlistCount: Int = 0,
    val permalinkUrl: String = "",
    val verified: Boolean = false,
) {
    val highResAvatarUrl: String?
        get() = upgradeSoundCloudArtwork(avatarUrl)
}

@Immutable
data class SoundCloudTrackPage(
    val tracks: List<SoundCloudTrack> = emptyList(),
    val nextHref: String? = null,
)

@Immutable
data class SoundCloudArtistProfile(
    val user: SoundCloudUser,
    val topTracks: List<SoundCloudTrack> = emptyList(),
    val tracks: List<SoundCloudTrack> = emptyList(),
    val tracksNextHref: String? = null,
    val playlists: List<SoundCloudPlaylist> = emptyList(),
    val reposts: List<SoundCloudTrack> = emptyList(),
    val repostsNextHref: String? = null,
)

@Immutable
data class SoundCloudStreamItem(
    val track: SoundCloudTrack,
    val isRepost: Boolean = false,
    val reposterName: String? = null,
    val createdAt: String? = null,
)

data class SoundCloudResolvedStream(
    val url: String,
    val mimeType: String,
    val bitrateKbps: Int? = null,
    val audioCodec: String? = null,
    val isPreview: Boolean = false,
)

sealed interface SoundCloudResolvedEntity {
    data class Track(val track: SoundCloudTrack) : SoundCloudResolvedEntity
    data class Playlist(val playlist: SoundCloudPlaylist) : SoundCloudResolvedEntity
    data class User(
        val id: Long,
        val username: String,
        val tracks: List<SoundCloudTrack>,
    ) : SoundCloudResolvedEntity
}

class SoundCloudAuthExpiredException(
    message: String = "SoundCloud session expired. Reconnect your account.",
) : IOException(message)

fun upgradeSoundCloudArtwork(url: String?): String? {
    val clean = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return clean.replace("-large.", "-t500x500.")
}

/**
 * Accepts either a raw `oauth_token` value (e.g. `2-298423-...`) or a full
 * `Cookie` header containing `oauth_token=...`.
 */
fun extractSoundCloudOAuthToken(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isBlank()) return null
    val match = Regex("""(?:^|;\s*)oauth_token=([^;\s]+)""").find(trimmed)
    if (match != null) {
        return match.groupValues[1].trim().removeSurrounding("\"").takeIf { it.isNotBlank() }
    }
    // Reject obvious multi-cookie strings that lacked oauth_token.
    if (trimmed.contains(';') || trimmed.contains('=')) return null
    return trimmed.removePrefix("OAuth ").trim().takeIf { it.isNotBlank() }
}
