package com.lastwave.app.data.playlist

import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.soundcloud.SoundCloudApi
import com.lastwave.app.data.soundcloud.SoundCloudAuthManager
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.playback.soundCloudTrackIdOrNull
import com.lastwave.app.playback.toGeneratedTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates local heart state and optional YouTube Music account likes:
 *
 * - Device-local files (no YouTube id) persist into [LocalOfflineRepository],
 *   isolated from online Liked Songs, Spotify, Last.fm, and YouTube sync.
 * - Online/streaming tracks persist into the local Liked Songs playlist via
 *   [LikedSongsManager].
 * - Both player controls use this same desired state; account sync follows it.
 */
@Singleton
class TrackLikeController @Inject constructor(
    private val likedSongsManager: LikedSongsManager,
    private val localOfflineRepository: LocalOfflineRepository,
    private val ytAuth: YtMusicAuthManager,
    private val soundCloudAuth: SoundCloudAuthManager,
    private val soundCloudApi: SoundCloudApi,
    private val applicationScope: CoroutineScope,
) {
    val youTubeConnection = ytAuth.connection

    val likedTrackKeys: StateFlow<Set<String>> = combine(
        likedSongsManager.likedTrackKeys,
        localOfflineRepository.likedUrls,
    ) { onlineKeys, offlineUrls ->
        if (offlineUrls.isEmpty()) onlineKeys
        else onlineKeys + offlineUrls.map { "local:$it" }
    }.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = likedSongsManager.likedTrackKeys.value +
            localOfflineRepository.likedUrls.value.map { "local:$it" },
    )

    fun isLiked(track: PlayableTrack, likedKeys: Set<String> = likedTrackKeys.value): Boolean =
        if (isDeviceLocalTrack(track)) {
            val norm = LocalAudioFormats.importedPathOrNull(track.playbackUrl) ?: return false
            localOfflineRepository.isLiked(norm) || "local:$norm" in likedKeys
        } else {
            track.toGeneratedTrack().isLikedIn(likedKeys)
        }

    /** Flips the local heart. Returns the new state; throws when storage could not be updated. */
    suspend fun toggle(track: PlayableTrack): Boolean {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            return localOfflineRepository.toggleLike(localUrl)
        }
        val newState = likedSongsManager.toggle(track.toGeneratedTrack())
        syncSoundCloudLikeIfApplicable(track, newState)
        return newState
    }

    /** Idempotent local like for artwork double-tap: it never unlikes. */
    suspend fun like(track: PlayableTrack): Boolean {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            localOfflineRepository.setLiked(localUrl, true)
            return true
        }
        val newState = likedSongsManager.like(track.toGeneratedTrack())
        syncSoundCloudLikeIfApplicable(track, newState)
        return newState
    }

    /** Idempotent media rating / explicit like command. */
    suspend fun setLiked(track: PlayableTrack, liked: Boolean): Boolean {
        val localUrl = deviceLocalUrl(track)
        if (localUrl != null) {
            localOfflineRepository.setLiked(localUrl, liked)
            return liked
        }
        val newState = likedSongsManager.setLiked(track.toGeneratedTrack(), liked)
        syncSoundCloudLikeIfApplicable(track, newState)
        return newState
    }

    private fun syncSoundCloudLikeIfApplicable(track: PlayableTrack, liked: Boolean) {
        val scId = track.soundCloudTrackIdOrNull() ?: return
        if (!soundCloudAuth.connection.value.isConnected) return
        applicationScope.launch {
            if (liked) soundCloudApi.likeTrack(scId) else soundCloudApi.unlikeTrack(scId)
        }
    }

    fun canUseYouTubeLike(track: PlayableTrack?): Boolean =
        track != null && ytAuth.connection.value.isConnected && youTubeIdOf(track) != null

    private fun isDeviceLocalTrack(track: PlayableTrack): Boolean = deviceLocalUrl(track) != null

    private fun deviceLocalUrl(track: PlayableTrack): String? {
        if (!track.videoId.isNullOrBlank() || !track.isLocalTrack()) return null
        return LocalAudioFormats.importedPathOrNull(track.playbackUrl)
    }

    private fun youTubeIdOf(track: PlayableTrack): String? =
        track.videoId?.takeIf { it.isNotBlank() } ?: track.toGeneratedTrack().youtubeVideoIdOrNull()

}
