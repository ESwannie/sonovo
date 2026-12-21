@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.playlist.LocalMusicHubViewModel
import com.lastwave.app.ui.playlist.LocalSortMemory
import com.lastwave.app.ui.playlist.LocalSortMode
import com.lastwave.app.ui.playlist.PlaylistViewModel

private data class TvLocalGroup(val id: String, val title: String, val tracks: List<GeneratedTrack>)

@Composable
fun TvLocalMusicScreen(
    onNavigate: (String) -> Unit,
    viewModel: LocalMusicHubViewModel = hiltViewModel(),
    library: PlaylistViewModel = hiltViewModel(),
) {
    val state by library.uiState.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val trackFolders by viewModel.trackFolders.collectAsStateWithLifecycle()
    val offlineLikes by viewModel.offlineLikedUrls.collectAsStateWithLifecycle()
    val offlinePlaylists by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    val autoScan by viewModel.autoScanEnabled.collectAsStateWithLifecycle()
    val filterNonMusic by viewModel.filterNonMusicAudio.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val initialSort = remember { LocalSortMemory.load(context) }
    var sort by rememberSaveable { mutableStateOf(initialSort.first) }
    var ascending by rememberSaveable { mutableStateOf(initialSort.second) }
    var tab by rememberSaveable { mutableStateOf("Songs") }
    var query by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var selection by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var optionsOpen by remember { mutableStateOf(false) }
    var drawerTrack by remember { mutableStateOf<GeneratedTrack?>(null) }
    var fullTrackActions by remember { mutableStateOf<PlayableTrack?>(null) }
    var playlistDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    var playlistDelete by remember { mutableStateOf(false) }
    var addSelection by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) { viewModel.setAutoScanEnabled(true); viewModel.rescan() }
    }
    LifecycleResumeEffect(Unit) { library.load(); onPauseOrDispose { } }
    val tracks = state.playlists.firstOrNull { it.mode == LOCAL_SONGS_MODE }?.tracks.orEmpty()
    val groups = remember(tracks, tab, folders, trackFolders, offlinePlaylists) {
        when (tab) {
            "Albums" -> tracks.groupBy { "${it.albumArtist ?: it.artist}\u0000${it.album.orEmpty()}" }.map { (id, songs) ->
                TvLocalGroup(
                    id,
                    "${songs.first().album ?: "Unknown album"} · ${songs.first().albumArtist ?: songs.first().artist}",
                    songs.sortedWith(compareBy({ it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }, { it.name.lowercase() })),
                )
            }
            "Artists" -> tracks.groupBy { it.albumArtist ?: it.artist }.map { (artist, songs) -> TvLocalGroup(artist, artist, songs) }
            "Folders" -> {
                val grouped = tracks.groupBy { trackFolders[it.url] ?: it.url.substringBeforeLast('/', "Device music") }.toMutableMap()
                folders.forEach { grouped.putIfAbsent(it.toString(), emptyList()) }
                grouped.map { (id, songs) ->
                    TvLocalGroup(id, folders.firstOrNull { it.toString() == id }?.let(viewModel::folderLabel) ?: id.substringAfterLast('/'), songs)
                }
            }
            "Playlists" -> {
                val byUrl = tracks.associateBy { LocalOfflineRepository.normalizeUrl(it.url) }
                offlinePlaylists.map { playlist ->
                    TvLocalGroup(playlist.id, playlist.name, playlist.trackUrls.mapNotNull { byUrl[LocalOfflineRepository.normalizeUrl(it)] })
                }
            }
            else -> emptyList()
        }
    }
    val group = groups.firstOrNull { it.id == groupId }
    val currentOffline = offlinePlaylists.firstOrNull { it.id == groupId }
    val displayed = remember(tracks, group, tab, offlineLikes, sort, ascending, query) {
        val source = group?.tracks ?: if (tab == "Liked") tracks.filter { LocalOfflineRepository.normalizeUrl(it.url) in offlineLikes } else tracks
        val filtered = source.filter { query.isBlank() || it.name.contains(query, true) || it.artist.contains(query, true) || it.album.orEmpty().contains(query, true) }
        val sorted = if (tab == "Albums" && group != null && sort == LocalSortMode.TITLE && ascending) filtered else when (sort) {
            LocalSortMode.TITLE -> filtered.sortedWith(compareBy({ it.name.lowercase() }, { it.artist.lowercase() }))
            LocalSortMode.ARTIST -> filtered.sortedWith(compareBy({ it.artist.lowercase() }, { it.name.lowercase() }))
            LocalSortMode.ALBUM -> filtered.sortedWith(compareBy({ it.album.orEmpty().lowercase() }, { it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }))
            LocalSortMode.TRACK_NUMBER -> filtered.sortedWith(compareBy({ it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }, { it.name.lowercase() }))
            LocalSortMode.DURATION -> filtered.sortedBy { it.durationMs ?: 0L }
            LocalSortMode.ADDED -> filtered
            LocalSortMode.FORMAT -> filtered.sortedWith(compareBy({ it.url.substringAfterLast('.', "").lowercase() }, { it.name.lowercase() }))
        }
        if (ascending) sorted else sorted.reversed()
    }
    val selectedTracks = tracks.filter { it.url in selection }
    BackHandler(groupId != null || selection.isNotEmpty()) {
        if (selection.isNotEmpty()) selection = emptyList() else groupId = null
    }
    fun play(index: Int, shuffle: Boolean = false) {
        viewModel.playTracks(displayed, index, group?.title ?: "Device music", shuffle)
        if (displayed.isNotEmpty()) onNavigate("tv_player")
    }

    Column(Modifier.fillMaxSize().tvFocusContainer(groupId), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader(
            title = group?.title ?: "Device Music",
            subtitle = "${displayed.size} tracks",
            onBack = if (groupId != null) ({ groupId = null }) else null,
            actions = {
                TvTextField(query, { query = it }, label = "Filter tracks…", searchIcon = true, modifier = Modifier.width(240.dp))
                if (displayed.isNotEmpty()) {
                    TvPillButton("Play", { play(0) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    TvPillButton("Shuffle", { play(0, true) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Shuffle)
                }
                TvIconCircleButton(Icons.Rounded.Tune, "Device music options", { optionsOpen = true }, size = 42.dp)
            },
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Songs", "Albums", "Artists", "Folders", "Playlists", "Liked").forEach { value ->
                TvFilterChip(
                    label = value,
                    selected = tab == value,
                    onClick = { tab = value; groupId = null; selection = emptyList() },
                )
            }
            val label = sort.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
            TvFilterChip(
                label = "Sort: $label ${if (ascending) "↑" else "↓"}",
                selected = false,
                icon = Icons.AutoMirrored.Rounded.Sort,
                onClick = {
                    sort = nextEnum(sort, LocalSortMode.entries)
                    LocalSortMemory.save(context, sort, ascending)
                },
            )
        }

        if (permissionDenied) TvMessage("Audio permission was denied. You can still add folders with the file picker.")

        if (selection.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TvFilterChip("Clear (${selection.size})", selected = true, onClick = { selection = emptyList() })
                TvFilterChip("Play next", selected = false, onClick = { viewModel.playNext(selectedTracks); selection = emptyList() })
                TvFilterChip("Add to queue", selected = false, onClick = { viewModel.addToQueue(selectedTracks); selection = emptyList() })
                TvFilterChip("Like", selected = false, onClick = { viewModel.setAllOfflineLiked(selectedTracks, true); selection = emptyList() })
                TvFilterChip("Add to playlist", selected = false, onClick = { addSelection = true })
                TvFilterChip("Remove", selected = false, onClick = { removeConfirm = true })
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (tab == "Folders" && groupId == null) item(key = "folders") { TvLocalFoldersPanel() }
            if (state.isLoading) item(key = "loading") { TvMessage("Loading device music…") }
            if (importState is com.lastwave.app.data.localmusic.LocalMusicLibrary.ImportState.Finished) {
                item(key = "finished") {
                    TvSettingRow(
                        title = "Device music scan finished",
                        value = "Dismiss",
                        onClick = { viewModel.acknowledgeReport(); library.load() },
                    )
                }
            }
            if (groups.isNotEmpty() && groupId == null) {
                itemsIndexed(groups.filter { query.isBlank() || it.title.contains(query, true) }, key = { index, item -> "$index:${item.id}" }) { _, item ->
                    TvTrackRowInternal(
                        title = item.title,
                        subtitle = "${item.tracks.size} tracks",
                        artworkUrl = item.tracks.firstOrNull()?.artworkUrl,
                        onClick = { groupId = item.id },
                    )
                }
            } else if (groups.isEmpty() && tab !in listOf("Songs", "Liked") && groupId == null) {
                item(key = "empty_groups") { TvMessage("No ${tab.lowercase()} yet.") }
            } else {
                if (displayed.isEmpty()) item(key = "empty") { TvMessage("No songs here. Add a music folder or enable auto scan in Options.") }
                itemsIndexed(displayed, key = { index, track -> "$index:${track.url}" }) { index, track ->
                    val liked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikes
                    val isSelected = track.url in selection
                    TvTrackRowInternal(
                        title = track.name,
                        subtitle = buildString {
                            append(track.artist)
                            if (liked) append(" · Liked")
                            if (isSelected) append(" · Selected")
                        },
                        artworkUrl = track.artworkUrl,
                        highlighted = isSelected,
                        badge = track.durationMs?.takeIf { it > 0L }?.let(::tvTime),
                        onClick = { play(index) },
                        onLongClickOrMenu = { drawerTrack = track },
                        trailing = {
                            TvIconCircleButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Track options",
                                onClick = { drawerTrack = track },
                                size = 40.dp,
                            )
                        },
                    )
                }
            }
        }
    }

    if (optionsOpen) {
        TvSlideOverDrawer(title = "Device Music Options", onDismiss = { optionsOpen = false }) {
            item {
                TvSettingRow(
                    title = "Auto scan device audio",
                    checked = autoScan,
                    onClick = {
                        if (autoScan || viewModel.hasAudioPermission()) viewModel.setAutoScanEnabled(!autoScan)
                        else permission.launch(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
                    },
                )
            }
            item {
                TvSettingRow(
                    title = "Hide non-music audio",
                    subtitle = "Skip short voice notes and ringtones",
                    checked = filterNonMusic,
                    onClick = { viewModel.setFilterNonMusicAudio(!filterNonMusic) },
                )
            }
            item {
                TvSettingRow(
                    title = "Sort direction",
                    value = if (ascending) "Ascending" else "Descending",
                    onClick = { ascending = !ascending; LocalSortMemory.save(context, sort, ascending) },
                )
            }
            item {
                TvSettingRow(
                    title = "New offline playlist",
                    onClick = { optionsOpen = false; rename = false; playlistName = ""; playlistDialog = true },
                )
            }
            if (currentOffline != null) {
                item {
                    TvSettingRow(
                        title = "Rename playlist",
                        onClick = { optionsOpen = false; rename = true; playlistName = currentOffline.name; playlistDialog = true },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Delete playlist",
                        onClick = { optionsOpen = false; playlistDelete = true },
                    )
                }
            }
        }
    }

    drawerTrack?.let { track ->
        val liked = LocalOfflineRepository.normalizeUrl(track.url) in offlineLikes
        val isSelected = track.url in selection
        TvSlideOverDrawer(title = track.name, onDismiss = { drawerTrack = null }) {
            item {
                TvSettingRow(
                    title = if (liked) "Remove offline like" else "Like offline",
                    onClick = { viewModel.toggleOfflineLike(track); drawerTrack = null },
                )
            }
            item {
                TvSettingRow(
                    title = if (isSelected) "Deselect track" else "Select for batch action",
                    onClick = {
                        selection = if (isSelected) selection - track.url else selection + track.url
                        drawerTrack = null
                    },
                )
            }
            item {
                TvSettingRow(
                    title = "More track actions",
                    subtitle = "Queue, playlist, metadata",
                    onClick = { drawerTrack = null; fullTrackActions = track.toPlayableTrack() },
                )
            }
        }
    }
    fullTrackActions?.let { playable -> TvTrackActions(playable, { fullTrackActions = null }) }

    if (playlistDialog) TvPlayerDialog(if (rename) "Rename offline playlist" else "New offline playlist", { playlistDialog = false }) {
        item { TvTextField(playlistName, { playlistName = it }, label = "Playlist name") }
        if (playlistName.isNotBlank()) item {
            TvPillButton("Save", {
                if (rename && currentOffline != null) viewModel.renameOfflinePlaylist(currentOffline.id, playlistName)
                else viewModel.createOfflinePlaylist(playlistName, selectedTracks)
                playlistDialog = false
            }, style = TvPillStyle.Primary, icon = Icons.Rounded.Add)
        }
    }
    if (addSelection) TvPlayerDialog("Add selected songs", { addSelection = false }) {
        if (offlinePlaylists.isEmpty()) item { TvMessage("Create an offline playlist first.") }
        items(offlinePlaylists, key = { it.id }) { playlist ->
            TvSettingRow(playlist.name, onClick = {
                viewModel.addTracksToOfflinePlaylist(playlist.id, selectedTracks)
                addSelection = false
                selection = emptyList()
            })
        }
    }
    if (playlistDelete && currentOffline != null) TvPlayerDialog("Delete ${currentOffline.name}?", { playlistDelete = false }) {
        item {
            TvPillButton("Delete playlist", {
                viewModel.deleteOfflinePlaylist(currentOffline.id)
                playlistDelete = false
                groupId = null
            }, style = TvPillStyle.Wine)
        }
    }
    if (removeConfirm) TvPlayerDialog("Remove ${selection.size} songs?", { removeConfirm = false }) {
        item {
            TvPillButton("Remove", {
                if (currentOffline != null) selectedTracks.forEach { viewModel.removeTrackFromOfflinePlaylist(currentOffline.id, it.url) }
                else viewModel.removeTracksFromLibrary(selectedTracks)
                removeConfirm = false
                selection = emptyList()
            }, style = TvPillStyle.Wine)
        }
    }
}
