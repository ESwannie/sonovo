package com.lastwave.app.ui.soundcloud

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.soundcloud.SoundCloudApi
import com.lastwave.app.data.soundcloud.SoundCloudArtistProfile
import com.lastwave.app.data.soundcloud.SoundCloudPlaylist
import com.lastwave.app.data.soundcloud.SoundCloudTrack
import com.lastwave.app.playback.MusicPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SoundCloudArtistTab { TRACKS, PLAYLISTS, REPOSTS }

@Immutable
data class SoundCloudArtistUiState(
    val userId: Long = 0L,
    val loading: Boolean = false,
    val loadingMoreTracks: Boolean = false,
    val loadingMoreReposts: Boolean = false,
    val error: String? = null,
    val profile: SoundCloudArtistProfile? = null,
    val tab: SoundCloudArtistTab = SoundCloudArtistTab.TRACKS,
    val selectedPlaylist: SoundCloudPlaylist? = null,
    val loadingPlaylist: Boolean = false,
)

@HiltViewModel
class SoundCloudArtistViewModel @Inject constructor(
    private val api: SoundCloudApi,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SoundCloudArtistUiState())
    val uiState: StateFlow<SoundCloudArtistUiState> = _uiState.asStateFlow()

    fun load(userId: Long, force: Boolean = false) {
        if (userId <= 0L) return
        val current = _uiState.value
        if (!force && current.userId == userId && (current.profile != null || current.loading)) return
        _uiState.update {
            it.copy(
                userId = userId,
                loading = true,
                error = null,
                selectedPlaylist = null,
                loadingPlaylist = false,
            )
        }
        viewModelScope.launch {
            try {
                val profile = api.getArtistProfile(userId)
                _uiState.update { it.copy(loading = false, profile = profile, error = null) }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "Could not load SoundCloud artist profile",
                    )
                }
            }
        }
    }

    fun selectTab(tab: SoundCloudArtistTab) {
        _uiState.update { it.copy(tab = tab, selectedPlaylist = null) }
    }

    fun loadMoreTracks() {
        val current = _uiState.value
        val profile = current.profile ?: return
        val next = profile.tracksNextHref?.takeIf { it.isNotBlank() } ?: return
        if (current.loadingMoreTracks) return
        _uiState.update { it.copy(loadingMoreTracks = true) }
        viewModelScope.launch {
            try {
                val page = api.getUserTracksPage(profile.user.id, limit = 50, nextHref = next)
                _uiState.update { state ->
                    val existing = state.profile ?: return@update state.copy(loadingMoreTracks = false)
                    val seen = existing.tracks.mapTo(HashSet(existing.tracks.size + page.tracks.size)) { it.id }
                    val merged = existing.tracks + page.tracks.filter { seen.add(it.id) }
                    state.copy(
                        loadingMoreTracks = false,
                        profile = existing.copy(
                            tracks = merged,
                            tracksNextHref = if (page.tracks.isEmpty()) null else page.nextHref,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
                _uiState.update { it.copy(loadingMoreTracks = false) }
            }
        }
    }

    fun loadMoreReposts() {
        val current = _uiState.value
        val profile = current.profile ?: return
        val next = profile.repostsNextHref?.takeIf { it.isNotBlank() } ?: return
        if (current.loadingMoreReposts) return
        _uiState.update { it.copy(loadingMoreReposts = true) }
        viewModelScope.launch {
            try {
                val page = api.getUserRepostsPage(profile.user.id, limit = 50, nextHref = next)
                _uiState.update { state ->
                    val existing = state.profile ?: return@update state.copy(loadingMoreReposts = false)
                    val seen = existing.reposts.mapTo(HashSet(existing.reposts.size + page.tracks.size)) { it.id }
                    val merged = existing.reposts + page.tracks.filter { seen.add(it.id) }
                    state.copy(
                        loadingMoreReposts = false,
                        profile = existing.copy(
                            reposts = merged,
                            repostsNextHref = if (page.tracks.isEmpty()) null else page.nextHref,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
                _uiState.update { it.copy(loadingMoreReposts = false) }
            }
        }
    }

    fun openPlaylist(playlist: SoundCloudPlaylist) {
        _uiState.update { it.copy(selectedPlaylist = playlist, loadingPlaylist = true) }
        viewModelScope.launch {
            try {
                val hydrated = api.getPlaylist(playlist.id)
                _uiState.update { it.copy(selectedPlaylist = hydrated, loadingPlaylist = false) }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
                _uiState.update { it.copy(loadingPlaylist = false) }
            }
        }
    }

    fun closePlaylist() {
        _uiState.update { it.copy(selectedPlaylist = null, loadingPlaylist = false) }
    }

    fun playTracks(tracks: List<SoundCloudTrack>, startIndex: Int, sourceLabel: String) {
        if (tracks.isEmpty()) return
        musicPlayer.playQueue(
            tracks = tracks.map { it.toPlayableTrack() },
            startIndex = startIndex.coerceIn(0, tracks.lastIndex),
            sourceLabel = sourceLabel,
            enableRadioContinuation = false,
        )
    }

    fun shuffleTracks(tracks: List<SoundCloudTrack>, sourceLabel: String) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        musicPlayer.playQueue(
            tracks = shuffled.map { it.toPlayableTrack() },
            startIndex = 0,
            sourceLabel = sourceLabel,
            enableRadioContinuation = false,
        )
    }
}
