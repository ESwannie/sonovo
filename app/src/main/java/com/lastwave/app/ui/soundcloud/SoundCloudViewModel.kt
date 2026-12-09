package com.lastwave.app.ui.soundcloud

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.soundcloud.SoundCloudApi
import com.lastwave.app.data.soundcloud.SoundCloudAuthExpiredException
import com.lastwave.app.data.soundcloud.SoundCloudAuthManager
import com.lastwave.app.data.soundcloud.SoundCloudConnection
import com.lastwave.app.data.soundcloud.SoundCloudPlaylist
import com.lastwave.app.data.soundcloud.SoundCloudStreamItem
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

enum class SoundCloudHubTab { STREAM, LIKES, PLAYLISTS }

@Immutable
data class SoundCloudHubUiState(
    val tab: SoundCloudHubTab = SoundCloudHubTab.STREAM,
    val loading: Boolean = false,
    val authExpired: Boolean = false,
    val error: String? = null,
    val streamItems: List<SoundCloudStreamItem> = emptyList(),
    val likedTracks: List<SoundCloudTrack> = emptyList(),
    val playlists: List<SoundCloudPlaylist> = emptyList(),
    val selectedPlaylist: SoundCloudPlaylist? = null,
    val loadingPlaylist: Boolean = false,
)

@HiltViewModel
class SoundCloudViewModel @Inject constructor(
    private val authManager: SoundCloudAuthManager,
    private val api: SoundCloudApi,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {

    val connection: StateFlow<SoundCloudConnection> = authManager.connection

    private val _uiState = MutableStateFlow(SoundCloudHubUiState())
    val uiState: StateFlow<SoundCloudHubUiState> = _uiState.asStateFlow()

    private val loadedTabs = mutableSetOf<SoundCloudHubTab>()

    init {
        viewModelScope.launch {
            authManager.connection.collect { conn ->
                if (conn.isConnected) {
                    _uiState.update { it.copy(authExpired = false, error = null) }
                    loadTab(_uiState.value.tab, force = true)
                } else {
                    loadedTabs.clear()
                    _uiState.value = SoundCloudHubUiState(tab = _uiState.value.tab)
                }
            }
        }
    }

    fun selectTab(tab: SoundCloudHubTab) {
        if (_uiState.value.tab == tab && _uiState.value.selectedPlaylist == null) return
        _uiState.update { it.copy(tab = tab, selectedPlaylist = null, error = null) }
        if (connection.value.isConnected && tab !in loadedTabs) {
            loadTab(tab, force = false)
        }
    }

    fun refresh() {
        val selected = _uiState.value.selectedPlaylist
        if (selected != null) {
            openPlaylist(selected)
        } else if (connection.value.isConnected) {
            loadTab(_uiState.value.tab, force = true)
        }
    }

    fun openPlaylist(playlist: SoundCloudPlaylist) {
        _uiState.update { it.copy(selectedPlaylist = playlist, loadingPlaylist = true, error = null) }
        viewModelScope.launch {
            try {
                val hydrated = api.getPlaylist(playlist.id)
                _uiState.update { it.copy(selectedPlaylist = hydrated, loadingPlaylist = false) }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: SoundCloudAuthExpiredException) {
                _uiState.update { it.copy(loadingPlaylist = false, authExpired = true, error = e.message) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loadingPlaylist = false,
                        error = e.message ?: "Could not load playlist tracks",
                    )
                }
            }
        }
    }

    fun closePlaylist() {
        _uiState.update { it.copy(selectedPlaylist = null, loadingPlaylist = false, error = null) }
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

    private fun loadTab(tab: SoundCloudHubTab, force: Boolean) {
        if (!force && tab in loadedTabs) return
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                when (tab) {
                    SoundCloudHubTab.STREAM -> {
                        val items = api.getStreamFeed(limit = 35)
                        loadedTabs += tab
                        _uiState.update { it.copy(loading = false, authExpired = false, streamItems = items) }
                    }
                    SoundCloudHubTab.LIKES -> {
                        val likes = api.getLikedTracks(limit = 60)
                        loadedTabs += tab
                        _uiState.update { it.copy(loading = false, authExpired = false, likedTracks = likes) }
                    }
                    SoundCloudHubTab.PLAYLISTS -> {
                        val playlists = api.getUserPlaylists(limit = 40)
                        loadedTabs += tab
                        _uiState.update { it.copy(loading = false, authExpired = false, playlists = playlists) }
                    }
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: SoundCloudAuthExpiredException) {
                _uiState.update { it.copy(loading = false, authExpired = true, error = e.message) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "Could not load SoundCloud data",
                    )
                }
            }
        }
    }
}
