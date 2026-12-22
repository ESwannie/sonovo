@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.ExternalPlaylistImportViewModel
import com.lastwave.app.ui.settings.ImportTab
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.YouTubePlaylistImportViewModel

/** The last message from a settings action; OK clears it. */
@Composable
private fun TvSettingsToast(viewModel: SettingsViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    state.toastMessage?.let { TvSettingRow(it, viewModel::dismissToast, value = "Dismiss") }
}

@Composable
internal fun TvScrobblingScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val connected by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val hasKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val authUrl by viewModel.lastFmAuthUrl.collectAsStateWithLifecycle()
    val connecting by viewModel.lastFmConnecting.collectAsStateWithLifecycle()
    val scrobbler by viewModel.scrobbler.collectAsStateWithLifecycle()
    var keysDialog by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    fun open(intent: Intent, unavailable: String) {
        try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { notice = unavailable }
    }
    val noBrowser = "This TV has no browser. Restore a backup from your phone instead."
    LaunchedEffect(authUrl) { authUrl?.let { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), noBrowser) } }
    LifecycleResumeEffect(Unit) { viewModel.onReturnedFromBrowser(); onPauseOrDispose { } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Last.fm and scrobbling")
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
            item(key = "toast") { TvSettingsToast(viewModel) }
            item(key = "lastfm") {
                TvSettingRow(
                    title = "Last.fm",
                    subtitle = if (connected) "Connected as ${session.username}" else null,
                    value = if (connected) "Disconnect" else "Connect",
                    onClick = { if (connected) disconnect = true else viewModel.beginLastFmConnect() },
                )
            }
            if (authUrl != null || connecting) item(key = "pending") {
                TvSettingRow(
                    title = if (connecting) "Connecting Last.fm…" else "Approve Sonovo in the browser, then come back",
                    value = "Cancel",
                    onClick = viewModel::cancelLastFmConnect,
                )
            }
            item(key = "listenbrainz") { TvScrobblerAccount(ExtraService.LISTENBRAINZ, viewModel) }
            item(key = "librefm") { TvScrobblerAccount(ExtraService.LIBREFM, viewModel) }
            item(key = "scrobble") {
                TvSettingRow("Scrobble what I play", { viewModel.setScrobblerEnabled(!scrobbler.enabled) }, checked = scrobbler.enabled)
            }
            item(key = "now_playing") {
                TvSettingRow("Show what I am playing now", { viewModel.setSubmitNowPlaying(!scrobbler.submitNowPlaying) }, checked = scrobbler.submitNowPlaying)
            }
            item(key = "threshold") {
                TvStepperRow(
                    label = "Scrobble after",
                    valueText = "${scrobbler.scrobblePercent}%",
                    canDecrease = scrobbler.scrobblePercent > 10,
                    canIncrease = scrobbler.scrobblePercent < 95,
                    onDecrease = { viewModel.setScrobblePercent(scrobbler.scrobblePercent - 5) },
                    onIncrease = { viewModel.setScrobblePercent(scrobbler.scrobblePercent + 5) },
                )
            }
            item(key = "api_key") { TvSettingRow("Last.fm API key", { keysDialog = true }, value = if (hasKey) "Added" else "Optional") }
            item(key = "listener") {
                TvSettingRow("Scrobble other apps", {
                    open(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "This TV has no notification access settings.")
                }, subtitle = "Needs notification access")
            }
        }
    }

    if (keysDialog) TvSlideOverDrawer("Last.fm API key", { keysDialog = false; key = ""; secret = "" }) {
        item { TvSecretInput("API key", key, { key = it }) }
        item { Spacer(Modifier.height(8.dp)) }
        item { TvSecretInput("API secret", secret, { secret = it }) }
        item { TvSettingRow("Save", { viewModel.saveApiCredentials(key, secret); key = ""; secret = ""; keysDialog = false }) }
        item { TvSettingRow("Create a key", { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.last.fm/api/account/create")), noBrowser) }, subtitle = "Opens last.fm") }
        if (hasKey) item { TvSettingRow("Remove the saved key", { viewModel.clearApiKey(); keysDialog = false }) }
    }
    if (state.showSessionKeyDialog) TvSlideOverDrawer("Turn on Last.fm scrobbling", { viewModel.dismissSessionKeyDialog(); password = "" }) {
        item { TvSecretInput("Last.fm password", password, { password = it }) }
        if (!state.sessionKeyLoading) item { TvSettingRow("Connect", { viewModel.submitPassword(password); password = "" }) }
        state.sessionKeyError?.let { error -> item { TvMessage(error) } }
    }
    if (disconnect) TvConfirmDrawer("Disconnect Last.fm?", "Your plays stop being sent to Last.fm.", "Disconnect", {
        viewModel.disconnectLastFm()
        disconnect = false
    }) { disconnect = false }
    notice?.let { TvNoticeDialog(it) { notice = null } }
}

@Composable
internal fun TvBackupScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, BuildConfig.VERSION_NAME)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleRestorePicked(uri)
    }
    fun pick(launch: () -> Unit) {
        try { launch() } catch (_: android.content.ActivityNotFoundException) { notice = "This TV has no file manager. Install one, then try again." }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Backup and restore", subtitle = "Backups include account sign-ins, so keep them private")
        TvSettingsToast(viewModel)
        TvSettingRow("Save a backup", { pick { backup.launch("sonovo-backup.json") } }, icon = Icons.Rounded.Download)
        TvSettingRow("Restore a backup", { pick { restore.launch(arrayOf("application/json", "text/plain", "*/*")) } }, icon = Icons.Rounded.Restore)
    }
    if (state.showRestoreConfirm) TvConfirmDrawer(
        title = "Restore this backup?",
        message = "It brings back ${state.pendingRestorePlaylistCount ?: 0} playlists and your settings.",
        confirmLabel = "Restore",
        onConfirm = { viewModel.confirmRestore { onNavigate(Screen.MainShell.route) } },
        onDismiss = viewModel::dismissRestoreConfirm,
    )
    notice?.let { TvNoticeDialog(it) { notice = null } }
}

@Composable
private fun TvSecretInput(label: String, value: String, onChange: (String) -> Unit) {
    TvTextField(
        value = value,
        onValueChange = onChange,
        label = label,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

@Composable
private fun TvScrobblerAccount(service: ExtraService, viewModel: SettingsViewModel) {
    val account by (if (service == ExtraService.LISTENBRAINZ) viewModel.listenBrainzAccount else viewModel.libreFmAccount).collectAsStateWithLifecycle()
    val connections by viewModel.scrobblerConnections.collectAsStateWithLifecycle()
    val connection = connections[service]
    var open by remember { mutableStateOf(false) }
    var disconnect by remember { mutableStateOf(false) }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TvSettingRow(
            title = service.displayName,
            subtitle = if (account.connected) "Connected as ${account.user}" else null,
            value = when {
                connection?.busy == true -> "Connecting…"
                account.connected -> "Disconnect"
                else -> "Connect"
            },
            onClick = {
                if (connection?.busy == true) return@TvSettingRow
                if (account.connected) disconnect = true else { server = account.server; open = true }
            },
        )
        connection?.error?.let { TvMessage(it) }
    }
    if (open) TvSlideOverDrawer(service.displayName, { open = false; secret = "" }) {
        if (service == ExtraService.LIBREFM) item { TvTextField(user, { user = it }, label = "Username") }
        item { TvSecretInput(if (service == ExtraService.LISTENBRAINZ) "User token" else "Password", secret, { secret = it }) }
        item { TvTextField(server, { server = it }, label = "Server (blank uses service default)") }
        item {
            TvSettingRow("Connect", {
                if (service == ExtraService.LISTENBRAINZ) viewModel.connectListenBrainz(secret, server)
                else viewModel.connectLibreFm(user, secret, server)
                secret = ""; open = false
            })
        }
    }
    if (disconnect) TvConfirmDrawer("Disconnect ${service.displayName}?", "Your plays stop being sent there.", "Disconnect", {
        viewModel.disconnectScrobbler(service)
        disconnect = false
    }) { disconnect = false }
}

@Composable
internal fun TvYouTubeSyncScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val connection by viewModel.ytConnection.collectAsStateWithLifecycle()
    val sync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val history by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val synced by viewModel.syncedPlaylistIds.collectAsStateWithLifecycle()
    val playlists by viewModel.allPlaylists.collectAsStateWithLifecycle()
    val remote by viewModel.ytAccountPlaylists.collectAsStateWithLifecycle()
    val hidden by viewModel.hiddenYtLibraryPlaylistIds.collectAsStateWithLifecycle()
    val channels by viewModel.ytChannels.collectAsStateWithLifecycle()
    val loading by viewModel.ytChannelsLoading.collectAsStateWithLifecycle()
    var selectChannels by remember { mutableStateOf(false) }
    var selectSync by remember { mutableStateOf(false) }
    var selectVisibility by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("YouTube sync", subtitle = if (connection.isConnected) null else "Connect YouTube Music in Settings first") {
            TvPillButton("Sync now", viewModel::syncYouTubeNow, icon = Icons.Rounded.Refresh)
        }
        Column {
            TvSettingsToast(viewModel)
            TvSettingRow("Sync playlists", { viewModel.setYtSyncEnabled(!sync) }, checked = sync)
            TvSettingRow("Sync listening history", { viewModel.setYtHistorySyncEnabled(!history) }, checked = history)
            TvSettingRow("Playlists to sync", { selectSync = true }, value = synced?.let { "${playlists.count { list -> list.id in it }} of ${playlists.size}" } ?: "All")
            TvSettingRow("Playlists shown in Library", { selectVisibility = true }, value = if (hidden.isEmpty()) "All" else "${hidden.size} hidden")
            TvSettingRow("Channel", { viewModel.loadYtChannels(); selectChannels = true }, value = connection.accountName)
        }
    }
    if (selectSync) TvSlideOverDrawer("Playlists to sync", { selectSync = false }) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Select all", { viewModel.selectAllPlaylistsForSync(true) }, style = TvPillStyle.Primary)
                TvPillButton("Select none", { viewModel.selectAllPlaylistsForSync(false) })
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            val checked = synced == null || playlist.id in synced.orEmpty()
            TvSettingRow(playlist.title, checked = checked, onClick = { viewModel.togglePlaylistSync(playlist.id, !checked) })
        }
    }
    if (selectVisibility) TvSlideOverDrawer("Playlists shown in Library", { selectVisibility = false }) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Show all", { viewModel.setAllYtLibraryPlaylistsVisible(true) }, style = TvPillStyle.Primary)
                TvPillButton("Hide all", { viewModel.setAllYtLibraryPlaylistsVisible(false) })
            }
        }
        items(remote, key = { it.id }) { playlist ->
            val visible = playlist.id !in hidden
            TvSettingRow(playlist.title, checked = visible, onClick = { viewModel.setYtLibraryPlaylistVisible(playlist.id, !visible) })
        }
    }
    if (selectChannels) TvSlideOverDrawer("Channel", { selectChannels = false }) {
        if (loading) item { TvMessage("Loading channels…") }
        itemsIndexed(channels, key = { index, channel -> "$index:${channel.channelId}:${channel.pageId}" }) { _, channel ->
            TvSettingRow(
                title = channel.accountName,
                value = if (channel.isActive) "In use" else null,
                onClick = { viewModel.selectYtChannel(channel); selectChannels = false },
            )
        }
    }
}

@Composable
internal fun TvExternalImportScreen(onNavigate: (String) -> Unit, viewModel: ExternalPlaylistImportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val connected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val playlists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val loading by viewModel.loadingUserPlaylists.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Import playlists",
            subtitle = "Bring playlists from Spotify, Apple Music, YouTube, or CSV files",
            actions = {
                TvPillButton("YouTube or file", { onNavigate(Screen.YouTubeImport.route) }, icon = Icons.Rounded.PlaylistAdd)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            item(key = "link") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvTextField(state.link, viewModel::onLinkChange, label = "Spotify or Apple Music playlist URL", modifier = Modifier.weight(1f))
                    if (!state.isLoading && !state.isImporting) {
                        TvPillButton("Preview", viewModel::loadPreview, style = TvPillStyle.Primary)
                    }
                }
            }
            if (state.isLoading) item(key = "loading") { TvMessage("Loading playlist…") }
            if (state.isImporting) item(key = "importing") { TvMessage(state.progress ?: "Importing playlist…") }
            state.errorMessage?.let { message -> item(key = "error") { TvMessage(message) } }
            state.preview?.let { preview ->
                item(key = "preview_header") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            TvHeading(preview.title)
                            Text("${preview.rows.size} tracks · ${preview.source.label}", style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!state.isImporting && !state.isLoading) {
                                TvPillButton("Import to library", { viewModel.import { saved -> onNavigate(Screen.PlaylistDetail.createRoute(saved.id)) } }, style = TvPillStyle.Primary)
                            }
                            TvPillButton("Close preview", viewModel::clearPreview)
                        }
                    }
                }
                itemsIndexed(preview.rows, key = { index, row -> "preview:$index:${row.title}:${row.artist}" }) { index, row ->
                    TvTrackRowInternal(title = "${index + 1}. ${row.title}", subtitle = row.artist, artworkUrl = null, onClick = {})
                }
            }
            item(key = "spotify_title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TvHeading("Spotify library")
                    if (connected) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvPillButton("Liked songs", viewModel::selectLikedSongs)
                            TvIconCircleButton(Icons.Rounded.Refresh, "Refresh Spotify playlists", viewModel::loadUserPlaylists)
                        }
                    }
                }
            }
            if (!connected) {
                item(key = "connect_spotify") {
                    TvSettingRow("Connect Spotify", subtitle = "Import your Spotify playlists directly", value = "Connect", onClick = { onNavigate("tv_spotify_account") })
                }
            } else {
                if (loading) item(key = "spotify_loading") { TvMessage("Loading Spotify playlists…") }
                items(playlists, key = { "spotify:${it.id}" }) { playlist ->
                    TvTrackRowInternal(playlist.name, playlist.trackCount?.let { "$it tracks" }, playlist.artworkUrl, { viewModel.selectUserPlaylist(playlist) })
                }
            }
        }
    }
}

@Composable
internal fun TvYouTubeImportScreen(onNavigate: (String) -> Unit, viewModel: YouTubePlaylistImportViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onImported: (List<com.lastwave.app.data.playlist.SavedPlaylist>) -> Unit = { saved ->
        onNavigate(saved.singleOrNull()?.id?.let(Screen.PlaylistDetail::createRoute) ?: Screen.Playlist.route)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: "Imported playlist.csv"
                val stream = context.contentResolver.openInputStream(uri)
                if (stream == null) viewModel.showError("Couldn't open this file.")
                else viewModel.importCsv(stream, name) { onImported(listOf(it)) }
            } catch (_: Exception) {
                viewModel.showError("Couldn't read this playlist file. Select it again.")
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader(
            title = "Choose playlists",
            actions = {
                if (state.selectedPlaylistIds.isNotEmpty() && !state.isImporting) {
                    TvPillButton("Import (${state.selectedPlaylistIds.size})", { viewModel.importSelected(onImported) }, style = TvPillStyle.Primary)
                }
            },
        )
        TvChipBar(
            options = ImportTab.entries,
            selected = state.selectedTab,
            onSelect = viewModel::selectTab,
            label = { stringResource(it.titleRes) },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = TvListPadding,
        ) {
            state.errorMessage?.let { error -> item(key = "error") { TvMessage(error) } }
            if (state.isImporting || state.isCsvImporting) item(key = "importing") { TvMessage(state.importProgress ?: "Importing…") }
            when (state.selectedTab) {
                ImportTab.LIBRARY -> {
                    item(key = "lib_actions") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!state.ytConnected) {
                                TvPillButton("Connect YouTube Music", { onNavigate("tv_youtube_account") }, style = TvPillStyle.Primary)
                            }
                            TvPillButton("Refresh library", { viewModel.loadLibrary(true) }, icon = Icons.Rounded.Refresh)
                            TvPillButton("Select all", { viewModel.selectAll(true) })
                            TvPillButton("Select none", { viewModel.selectAll(false) })
                        }
                    }
                }
                ImportTab.SEARCH -> {
                    item(key = "search_row") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvTextField(state.query, viewModel::onQueryChange, label = "Find YouTube playlists…", searchIcon = true, modifier = Modifier.weight(1f))
                            TvPillButton("Search", { viewModel.search() }, style = TvPillStyle.Primary, icon = Icons.Rounded.Search)
                        }
                    }
                }
                ImportTab.LINK -> {
                    item(key = "link_row") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvTextField(state.directLink, viewModel::onDirectLinkChange, label = "YouTube Music playlist link", modifier = Modifier.weight(1f))
                            TvPillButton("Preview", { viewModel.resolveDirectLink() }, style = TvPillStyle.Primary)
                        }
                    }
                }
                ImportTab.CSV -> item(key = "file_picker") {
                    TvPillButton(
                        label = "Choose playlist file",
                        onClick = {
                            try { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                            catch (_: android.content.ActivityNotFoundException) {
                                viewModel.showError("A document provider is unavailable on this TV. Use a playlist link instead.")
                            }
                        },
                        style = TvPillStyle.Primary,
                        icon = Icons.Rounded.FolderOpen,
                    )
                }
            }
            if (state.isSearching || state.isLoadingLibrary || state.isPreviewLoading) item(key = "loading") { TvMessage("Loading playlists…") }
            val playlists = when (state.selectedTab) {
                ImportTab.LIBRARY -> state.libraryPlaylists
                ImportTab.SEARCH -> state.searchResults
                else -> emptyList()
            }
            itemsIndexed(playlists, key = { index, playlist -> "playlist:$index:${playlist.id}" }) { _, playlist ->
                val selected = playlist.id in state.selectedPlaylistIds
                TvTrackRowInternal(
                    title = playlist.title,
                    subtitle = playlist.author,
                    artworkUrl = playlist.artworkUrl,
                    highlighted = selected,
                    onClick = { viewModel.loadPreview(playlist.id) },
                    trailing = {
                        TvFilterChip(if (selected) "Selected" else "Select", selected = selected, onClick = { viewModel.togglePlaylistSelection(playlist.id) })
                    },
                )
            }
            state.previewPlaylist?.let { preview ->
                item(key = "preview_header") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        TvHeading(preview.title)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!state.isImporting) TvPillButton("Import playlist", { viewModel.importPreview(onImported) }, style = TvPillStyle.Primary)
                            TvPillButton("Close", viewModel::dismissPreview)
                        }
                    }
                }
                itemsIndexed(preview.tracks, key = { index, track -> "preview:$index:${track.videoId}" }) { _, track ->
                    TvTrackRowInternal(track.title, track.artist, track.artworkUrl, onClick = {})
                }
            }
        }
    }
}
