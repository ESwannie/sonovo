@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.lastwave.app.tv

import android.app.Activity
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.download.SafTreeFiles
import com.lastwave.app.data.jam.ChatMessagePayload
import com.lastwave.app.data.jam.JamProtocolConstants
import com.lastwave.app.data.jam.parseJamCode
import com.lastwave.app.data.local.DownloadFolderStructure
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.ui.jam.LastWaveJamViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalAddToPlaylist
import com.lastwave.app.ui.settings.*

@Composable
internal fun TvDownloadsScreen(
    onNavigate: (String) -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
    storage: StorageViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val tracks by viewModel.downloadedTracks.collectAsStateWithLifecycle()
    val artists by viewModel.downloadedArtists.collectAsStateWithLifecycle()
    val albums by viewModel.downloadedAlbums.collectAsStateWithLifecycle()
    val active by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val bytes by viewModel.totalBytes.collectAsStateWithLifecycle()
    val lyrics by viewModel.downloadLyrics.collectAsStateWithLifecycle()
    val songSort by viewModel.songSort.collectAsStateWithLifecycle()
    val artistSort by viewModel.artistSort.collectAsStateWithLifecycle()
    val albumSort by viewModel.albumSort.collectAsStateWithLifecycle()
    val folder by viewModel.downloadFolder.collectAsStateWithLifecycle()
    val tree by viewModel.downloadTreeUri.collectAsStateWithLifecycle()
    val structure by viewModel.downloadStructure.collectAsStateWithLifecycle()
    val albumArtist by viewModel.useAlbumArtistForFolders.collectAsStateWithLifecycle()
    val primaryArtist by viewModel.primaryArtistOnly.collectAsStateWithLifecycle()
    val addToPlaylist = LocalAddToPlaylist.current
    var tab by rememberSaveable { mutableStateOf("Songs") }
    var query by rememberSaveable { mutableStateOf("") }
    var losslessOnly by rememberSaveable { mutableStateOf(false) }
    var lyricsOnly by rememberSaveable { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var folderInput by remember(folder) { mutableStateOf(folder) }
    var artistName by rememberSaveable { mutableStateOf<String?>(null) }
    var albumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var consentTrack by remember { mutableStateOf<DownloadedTrackEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        consentTrack?.let { viewModel.onDeleteConsentResult(it, result.resultCode == Activity.RESULT_OK) }
        consentTrack = null
    }
    val location = rememberLauncherForActivityResult(PersistableOpenDocumentTree()) { uri ->
        if (uri != null && SafTreeFiles.takePersistedAccess(context, uri)) viewModel.setDownloadTreeUri(uri.toString())
    }
    LaunchedEffect(viewModel) {
        viewModel.deleteEvents.collect { event ->
            when (event) {
                is DownloadsViewModel.DeleteEvent.NeedsConsent -> {
                    consentTrack = event.track
                    runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                        consentTrack = null
                        message = "The system couldn't open deletion approval. The file was kept."
                    }
                }
                DownloadsViewModel.DeleteEvent.Failed -> message = "Couldn't delete the file."
            }
        }
    }
    ManagementStorageEvents(storage) { message = it }
    val detailTracks = when {
        artistName != null -> artists.firstOrNull { it.name == artistName }?.tracks.orEmpty()
        albumKey != null -> albums.firstOrNull { "${it.title}|${it.artist}" == albumKey }?.tracks.orEmpty()
        else -> null
    }
    BackHandler(searching || artistName != null || albumKey != null) {
        if (searching) { searching = false; query = "" } else { artistName = null; albumKey = null }
    }
    val songs = remember(tracks, detailTracks, query, losslessOnly, lyricsOnly, songSort) {
        (detailTracks ?: tracks).filter {
            (query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)) &&
                (!losslessOnly || it.isLossless) && (!lyricsOnly || it.hasLyrics)
        }.let { list ->
            when (songSort) {
                SongSortOption.RECENT -> list.sortedByDescending { it.downloadedAtMillis }
                SongSortOption.OLDEST -> list.sortedBy { it.downloadedAtMillis }
                SongSortOption.TITLE_AZ -> list.sortedBy { it.title.lowercase() }
                SongSortOption.ARTIST_AZ -> list.sortedBy { it.artist.lowercase() }
                SongSortOption.SIZE_DESC -> list.sortedByDescending { it.fileSizeBytes }
            }
        }
    }
    val orderedArtists = remember(artists, artistSort, query) {
        artists.filter { it.name.contains(query, true) }.let { list ->
            when (artistSort) {
                ArtistSortOption.NAME_AZ -> list.sortedBy { it.name.lowercase() }
                ArtistSortOption.MOST_SONGS -> list.sortedByDescending { it.tracks.size }
                ArtistSortOption.STORAGE_SIZE -> list.sortedByDescending { it.totalSizeBytes }
            }
        }
    }
    val orderedAlbums = remember(albums, albumSort, query) {
        albums.filter { it.title.contains(query, true) || it.artist.contains(query, true) }.let { list ->
            when (albumSort) {
                AlbumSortOption.TITLE_AZ -> list.sortedBy { it.title.lowercase() }
                AlbumSortOption.ARTIST_AZ -> list.sortedBy { it.artist.lowercase() }
                AlbumSortOption.MOST_TRACKS -> list.sortedByDescending { it.tracks.size }
                AlbumSortOption.RECENT -> list.sortedByDescending { it.tracks.maxOfOrNull { track -> track.downloadedAtMillis } ?: 0L }
            }
        }
    }
    val inSongs = tab == "Songs" || artistName != null || albumKey != null

    Column(Modifier.fillMaxSize().tvFocusContainer(artistName ?: albumKey), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val actions: @Composable RowScope.() -> Unit = {
            if (inSongs && songs.isNotEmpty()) {
                TvPillButton("Play", { viewModel.playTracks(songs); onNavigate("tv_player") }, icon = Icons.Rounded.PlayArrow)
                TvPillButton("Shuffle", { viewModel.playTracks(songs, startShuffled = true); onNavigate("tv_player") }, icon = Icons.Rounded.Shuffle)
            }
            TvIconCircleButton(Icons.Rounded.MoreHoriz, "Sort, search and options", { optionsOpen = true })
        }
        if (detailTracks != null) {
            TvScreenHeader(artistName ?: albumKey.orEmpty().substringBefore('|'), actions = actions)
        } else {
            TvLibraryHeader(Screen.Downloads.route, onNavigate, actions)
            TvChipBar(listOf("Songs", "Artists", "Albums"), tab, { tab = it }, { it })
        }
        if (searching) TvTextField(query, { query = it }, label = "Search downloads", searchIcon = true)

        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            val transfers = active.values.filter { !it.isFinished }
            if (transfers.isNotEmpty()) {
                item("active_title") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        TvHeading("Active downloads")
                        TvPillButton("Cancel all", viewModel::cancelAllDownloads)
                    }
                }
                items(transfers, key = { "active:${it.key}" }) { transfer ->
                    TvSettingRow(
                        title = transfer.title,
                        subtitle = transfer.error ?: if (transfer.isWaitingForConnection) "Waiting for network" else "Downloading…",
                        value = if (transfer.error != null) "Cancel" else "${transfer.progressPercent}% · Cancel",
                        onClick = { viewModel.cancelDownload(transfer.key) },
                    )
                }
            }

            if (inSongs) {
                if (songs.isEmpty()) {
                    item("empty") { TvMessage(if (tracks.isEmpty()) "Songs you download appear here." else "No downloaded songs match.") }
                }
                items(songs, key = { it.id }) { track ->
                    TvTrackRowInternal(
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        badge = track.formatBadge,
                        onClick = { viewModel.playTrack(track, songs); onNavigate("tv_player") },
                        onLongClickOrMenu = { selected = track },
                    )
                }
            } else if (tab == "Artists") {
                items(orderedArtists, key = { it.name }) { artist ->
                    TvTrackRowInternal(
                        title = artist.name,
                        subtitle = "${artist.tracks.size} songs · ${artist.albumCount} albums",
                        artworkUrl = artist.artworkUrl,
                        onClick = { artistName = artist.name },
                    )
                }
            } else {
                items(orderedAlbums, key = { "${it.title}|${it.artist}" }) { album ->
                    TvTrackRowInternal(
                        title = album.title,
                        subtitle = "${album.artist} · ${album.tracks.size} songs",
                        artworkUrl = album.artworkUrl,
                        onClick = { albumKey = "${album.title}|${album.artist}" },
                    )
                }
            }
        }
    }

    if (optionsOpen) {
        TvSlideOverDrawer(
            title = "Downloads",
            onDismiss = { optionsOpen = false },
            subtitle = "${tracks.size} songs · ${Formatter.formatFileSize(context, bytes ?: 0L)}",
        ) {
            item {
                when {
                    inSongs -> TvSettingRow("Sort", { viewModel.setSongSort(nextEnum(songSort, SongSortOption.entries)) }, value = songSort.label)
                    tab == "Artists" -> TvSettingRow("Sort", { viewModel.setArtistSort(nextEnum(artistSort, ArtistSortOption.entries)) }, value = artistSort.label)
                    else -> TvSettingRow("Sort", { viewModel.setAlbumSort(nextEnum(albumSort, AlbumSortOption.entries)) }, value = albumSort.label)
                }
            }
            item { TvSettingRow("Search downloads", { optionsOpen = false; searching = true }, icon = Icons.Rounded.Search) }
            if (inSongs) {
                item { TvSettingRow("Lossless only", { losslessOnly = !losslessOnly }, checked = losslessOnly) }
                item { TvSettingRow("With lyrics only", { lyricsOnly = !lyricsOnly }, checked = lyricsOnly) }
            }
            item {
                TvSettingRow("Download lyrics too", checked = lyrics, onClick = { viewModel.setDownloadLyrics(!lyrics) })
            }
            item {
                TvSettingRow(
                    title = "Folders by",
                    value = stringResource(structure.titleRes),
                    onClick = { viewModel.setDownloadStructure(nextEnum(structure, DownloadFolderStructure.entries)) },
                )
            }
            item {
                TvSettingRow("Album artist folders", checked = albumArtist, onClick = { viewModel.setUseAlbumArtistForFolders(!albumArtist) })
            }
            item {
                TvSettingRow("Primary artist only", checked = primaryArtist, onClick = { viewModel.setPrimaryArtistOnly(!primaryArtist) })
            }
            item {
                TvTextField(folderInput, { folderInput = it }, label = "Music subfolder name")
            }
            item {
                TvSettingRow(
                    title = "Save folder name",
                    subtitle = viewModel.describeCustomLocation() ?: "Music/$folder",
                    value = "Save",
                    onClick = { viewModel.setDownloadFolder(folderInput) },
                )
            }
            item {
                TvSettingRow("Choose custom folder", onClick = {
                    runCatching { location.launch(null) }.onFailure { message = "No folder picker is installed on this TV." }
                })
            }
            item { TvSettingRow("Open in file manager", onClick = viewModel::openInFileManager) }
            if (tree.isNotBlank()) {
                item { TvSettingRow("Use default Music folder", onClick = viewModel::clearDownloadTreeUri) }
            }
            item {
                TvSettingRow("Clear history only", onClick = {
                    optionsOpen = false
                    confirm = "Remove download history while keeping the audio files?" to viewModel::clearHistoryOnly
                })
            }
            item {
                TvSettingRow("Delete all downloads", onClick = {
                    optionsOpen = false
                    confirm = "Delete all downloaded music files?" to storage::deleteDownloadedMusic
                })
            }
        }
    }

    selected?.let { track ->
        TvSlideOverDrawer(title = track.title, onDismiss = { selected = null }) {
            item { TvSettingRow("Play next", onClick = { selected = null; viewModel.playNext(track) }) }
            item { TvSettingRow("Add to queue", onClick = { selected = null; viewModel.addToQueue(track) }) }
            item { TvSettingRow("Add to playlist", onClick = { selected = null; addToPlaylist(track.toPlayableTrack()) }) }
            item {
                TvSettingRow("Delete audio file", onClick = {
                    selected = null
                    confirm = "Delete ${track.title} from this device?" to { viewModel.deleteTrack(track) }
                })
            }
            item {
                TvSettingRow("Remove history only", onClick = {
                    selected = null
                    confirm = "Remove ${track.title} from history while keeping its file?" to { viewModel.deleteHistoryRecordOnly(track) }
                })
            }
        }
    }
    confirm?.let { (text, action) -> TvConfirmDrawer("Are you sure?", text, "Yes, continue", { action(); confirm = null }) { confirm = null } }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
internal fun TvStorageScreen(onNavigate: (String) -> Unit, viewModel: StorageViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    ManagementStorageEvents(viewModel) { message = it }
    LaunchedEffect(viewModel) { viewModel.refreshCacheUsage() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader("Storage and cache")
        LazyColumn(modifier = Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
            item("usage") {
                val parts = listOf(
                    Triple("Downloads", state.downloadBytes, TvColors.WineHi),
                    Triple("Streamed audio", state.streamedAudioCacheBytes, TvColors.Soft),
                    Triple("Artwork", state.artworkCacheBytes, TvColors.Muted),
                )
                Column(Modifier.padding(horizontal = TvGutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("${Formatter.formatFileSize(context, parts.sumOf { it.second })} used", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                    Row(Modifier.fillMaxWidth().height(10.dp).background(TvColors.Surface2), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        parts.filter { it.second > 0L }.forEach { (_, size, color) -> Spacer(Modifier.weight(size.toFloat()).fillMaxHeight().background(color)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        parts.forEach { (label, size, _) ->
                            TvStatCard(label, Formatter.formatFileSize(context, size), Modifier.weight(1f), if (label == "Downloads") "${state.downloadCount} songs" else null)
                        }
                    }
                }
            }
            item("limit") {
                val limits = listOf(128, 192, 256, 320, 512, 768, 1024, 1536, 2048, 3072, 4000)
                val lower = limits.lastOrNull { it < state.cacheLimitMb }
                val higher = limits.firstOrNull { it > state.cacheLimitMb }
                TvStepperRow(
                    label = "Audio cache limit",
                    valueText = "${state.cacheLimitMb} MB",
                    canDecrease = lower != null,
                    canIncrease = higher != null,
                    onDecrease = { lower?.let(viewModel::setCacheLimit) },
                    onIncrease = { higher?.let(viewModel::setCacheLimit) },
                )
            }
            item("clear") {
                TvSettingRow(
                    title = "Clear cache",
                    subtitle = "Keeps your downloads",
                    onClick = { confirm = "Clear cached artwork and streamed audio? Downloaded music will be kept." to viewModel::clearCache },
                )
            }
            if (state.downloadCount > 0) {
                item("delete") {
                    TvSettingRow(
                        title = "Delete all downloads",
                        onClick = { confirm = "Delete all ${state.downloadCount} downloaded songs from this device?" to viewModel::deleteDownloadedMusic },
                    )
                }
            }
        }
    }
    confirm?.let { (text, action) -> TvConfirmDrawer("Are you sure?", text, "Yes, continue", { action(); confirm = null }) { confirm = null } }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
internal fun TvJamScreen(onNavigate: (String) -> Unit, initialCode: String? = null, viewModel: LastWaveJamViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val chats by viewModel.chatMessages.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val cooldown by viewModel.cooldownUntilMs.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var section by rememberSaveable { mutableStateOf("Chat") }
    var chatInput by rememberSaveable { mutableStateOf("") }
    var roomInput by rememberSaveable { mutableStateOf(initialCode.orEmpty()) }
    var server by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var reply by remember { mutableStateOf<ChatMessagePayload?>(null) }
    var selectedChat by remember { mutableStateOf<ChatMessagePayload?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(initialCode) {
        if (!initialCode.isNullOrBlank() && !state.isConnected) {
            viewModel.setPendingCode(parseJamCode(initialCode))
            viewModel.joinJamSession()
        }
    }
    val canControl = state.isHost || state.roomMode == JamProtocolConstants.MODE_COLLABORATIVE
    val modes = listOf(JamProtocolConstants.MODE_COLLABORATIVE, JamProtocolConstants.MODE_HOST_ONLY)

    Column(Modifier.fillMaxSize().tvFocusContainer(state.isConnected), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = if (state.isConnected) state.roomName.ifBlank { "Jam · ${state.roomCode}" } else "Listen together",
            subtitle = if (state.isConnected) "Code ${state.roomCode} · ${state.participants.size} listening" else "Play the same music in sync on phones and TVs",
            actions = if (state.isConnected) ({
                TvPillButton("Copy code", { clipboard.setText(AnnotatedString(state.roomCode)); message = "Room code copied: ${state.roomCode}" }, icon = Icons.Rounded.ContentCopy)
                TvPillButton("Share", {
                    runCatching { viewModel.shareInvite(state.roomCode) }.onFailure { message = "Invite friends with room code ${state.roomCode}." }
                }, icon = Icons.Rounded.Share)
                TvPillButton("Leave", viewModel::leaveSession, icon = Icons.Rounded.ExitToApp)
            }) else null,
        )

        state.errorMessage?.let { error -> TvMessage(error) }

        if (!state.isConnected) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = TvListPadding) {
                    item { TvHeading("Join a room") }
                    item { TvTextField(state.pendingDisplayName, viewModel::setPendingDisplayName, label = "Your name") }
                    if (state.isConnecting) {
                        item { TvMessage("Connecting to Jam room…") }
                        item { TvPillButton("Cancel", viewModel::leaveSession) }
                    } else {
                        item { TvTextField(roomInput, { roomInput = it }, label = "Room code or invite link") }
                        item {
                            TvPillButton(
                                label = "Join",
                                onClick = {
                                    val code = parseJamCode(roomInput)
                                    viewModel.setPendingCode(code)
                                    viewModel.joinJamSession(code)
                                },
                                style = TvPillStyle.Primary,
                                icon = Icons.Rounded.GroupAdd,
                            )
                        }
                    }
                }

                LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = TvListPadding) {
                    item { TvHeading("Host a room") }
                    item {
                        TvChipBar(
                            options = modes,
                            selected = state.roomMode,
                            onSelect = viewModel::setPendingRoomMode,
                            label = { if (it == JamProtocolConstants.MODE_COLLABORATIVE) "Everyone chooses songs" else "Only the host" },
                        )
                    }
                    if (!state.isConnecting) {
                        item {
                            TvPillButton("Create a room", { viewModel.startJamSession() }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                        }
                    }
                    item { TvTextField(server, { server = it }, label = "Jam server URL") }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvPillButton("Save server", { viewModel.setCustomServerUrl(server) })
                            TvPillButton("Reset", viewModel::resetServerUrl)
                        }
                    }
                }
            }
        } else {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                LazyColumn(Modifier.weight(1f).focusRestorer(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = TvListPadding) {
                    item("track") {
                        TvTrackRowInternal(
                            title = state.currentTrackTitle.ifBlank { "Nothing playing" },
                            subtitle = state.currentTrackArtist,
                            artworkUrl = state.currentArtworkUrl,
                            highlighted = state.isPlaying,
                            onClick = { message = "${state.currentTrackTitle}\n${state.currentTrackArtist}" },
                        )
                    }
                    if (cooldown > 0L) {
                        item("cooldown") {
                            TvMessage("Pause and skip are temporarily locked until ${java.text.DateFormat.getTimeInstance().format(java.util.Date(cooldown))}.")
                        }
                    }
                    if (canControl) {
                        item("controls") {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (cooldown == 0L) {
                                    TvIconCircleButton(Icons.Rounded.FastRewind, "Rewind 10s", {
                                        viewModel.seekTo((viewModel.progress.value.positionMs - 10_000L).coerceAtLeast(0L))
                                    })
                                    TvIconCircleButton(Icons.Rounded.SkipPrevious, "Previous", viewModel::skipPrevious)
                                }
                                if (!state.isPlaying || cooldown == 0L) {
                                    TvIconCircleButton(
                                        icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                                        onClick = viewModel::togglePlayback,
                                        size = 56.dp,
                                        primary = true,
                                    )
                                }
                                if (cooldown == 0L) {
                                    TvIconCircleButton(Icons.Rounded.SkipNext, "Next", viewModel::skipNext)
                                    TvIconCircleButton(Icons.Rounded.FastForward, "Forward 10s", {
                                        val progress = viewModel.progress.value
                                        val target = progress.positionMs + 10_000L
                                        viewModel.seekTo(if (progress.durationMs > 0) target.coerceAtMost(progress.durationMs) else target)
                                    })
                                }
                                TvPillButton("Find music", { onNavigate(Screen.Search.createRoute()) }, icon = Icons.Rounded.Search)
                            }
                        }
                    } else {
                        item("host_only") { TvMessage("Playback is controlled by the host.") }
                    }
                    if (state.isHost && !state.isRadio) {
                        item("modes") {
                            TvChipBar(
                                options = modes,
                                selected = state.roomMode,
                                onSelect = viewModel::changeActiveRoomMode,
                                label = { if (it == JamProtocolConstants.MODE_COLLABORATIVE) "Everyone chooses songs" else "Only the host" },
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvChipBar(listOf("Chat", "People", "Queue"), section, { section = it }, { it })
                    LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
                        when (section) {
                            "Chat" -> {
                                reply?.let { target ->
                                    item("reply") {
                                        TvSettingRow(
                                            title = "Replying to ${target.userName}",
                                            subtitle = target.text,
                                            value = "Cancel",
                                            onClick = { reply = null },
                                        )
                                    }
                                }
                                item("input") {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TvTextField(chatInput, { chatInput = it }, label = "Send a message…", modifier = Modifier.weight(1f))
                                        if (chatInput.isNotBlank()) {
                                            TvPillButton("Send", {
                                                viewModel.sendChat(chatInput, reply?.id)
                                                chatInput = ""
                                                reply = null
                                            }, style = TvPillStyle.Primary, icon = Icons.Rounded.Send)
                                        }
                                    }
                                }
                                if (chats.isEmpty()) item("empty_chat") { TvMessage("No messages yet.") }
                                itemsIndexed(chats, key = { index, chat -> "chat:$index:${chat.id}" }) { _, chat ->
                                    TvSettingRow(title = chat.userName, subtitle = chat.text, value = "Reply", onClick = { selectedChat = chat })
                                }
                            }
                            "People" -> {
                                items(state.participants, key = { it.userId }) { person ->
                                    val role = when {
                                        person.isCoHost -> "Co-host"
                                        person.isHost -> "Host"
                                        else -> "Listener"
                                    }
                                    val canManage = state.isMainHost && person.userId != state.myUserId
                                    val actionLabel = when {
                                        !canManage -> role
                                        state.isRadio -> "Make admin"
                                        person.isCoHost -> "Remove host"
                                        state.coHostId.isEmpty() -> "Make host"
                                        else -> role
                                    }
                                    TvSettingRow(
                                        title = person.name + if (person.userId == state.myUserId) " (You)" else "",
                                        subtitle = role,
                                        value = actionLabel,
                                        onClick = {
                                            when {
                                                !canManage -> message = "${person.name} · $role"
                                                state.isRadio -> viewModel.makeAdmin(person.userId)
                                                person.isCoHost -> viewModel.revokeHost(person.userId)
                                                state.coHostId.isEmpty() -> viewModel.grantHost(person.userId)
                                                else -> message = "${person.name} · $role"
                                            }
                                        },
                                    )
                                }
                            }
                            "Queue" -> {
                                if (state.queue.isEmpty()) item("empty_queue") { TvMessage("Nothing queued.") }
                                itemsIndexed(state.queue, key = { index, track -> "queue:$index:${track.id}" }) { _, track ->
                                    TvTrackRowInternal(track.title, track.artist, track.artworkUrl, { message = "${track.title}\n${track.artist}" })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    selectedChat?.let { chat ->
        TvSlideOverDrawer(chat.userName, { selectedChat = null }) {
            item { TvMessage(chat.text) }
            item { TvSettingRow("Reply", { reply = chat; selectedChat = null }) }
        }
    }
    notice?.let { TvNoticeDialog(it.message, viewModel::clearNotice) }
    message?.let { TvNoticeDialog(it) { message = null } }
}

@Composable
private fun ManagementStorageEvents(viewModel: StorageViewModel, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val message by rememberUpdatedState(onMessage)
    var pending by remember { mutableStateOf<List<DownloadedTrackEntity>?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        pending?.let { viewModel.onDeleteDownloadedMusicConsentResult(it, result.resultCode == Activity.RESULT_OK) }
        pending = null
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is StorageViewModel.Event.Message -> message(context.getString(event.stringRes))
                is StorageViewModel.Event.DeleteConsentRequired -> {
                    pending = event.tracks
                    runCatching { consent.launch(IntentSenderRequest.Builder(event.request).build()) }.onFailure {
                        pending = null
                        message("The system couldn't open deletion approval. The remaining files were kept.")
                    }
                }
            }
        }
    }
}
