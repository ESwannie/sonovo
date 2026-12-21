@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.local.AppLanguage
import com.lastwave.app.data.local.nativeDisplayName
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.ExternalPlaylistImportViewModel
import com.lastwave.app.ui.settings.ImportTab
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.YouTubePlaylistImportViewModel

private enum class TvIntegrationsSection(val label: String, val icon: ImageVector) {
    ACCOUNTS("Accounts", Icons.Rounded.AccountCircle),
    SCROBBLING("Scrobbling", Icons.Rounded.History),
    YOUTUBE_SYNC("YouTube Sync", Icons.Rounded.CloudSync),
    BACKUP("Backup & Import", Icons.Rounded.Backup),
    LANGUAGE("Language", Icons.Rounded.Language),
}

@Composable
internal fun TvIntegrationsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val lastFmConnected by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val hasKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val authUrl by viewModel.lastFmAuthUrl.collectAsStateWithLifecycle()
    val connecting by viewModel.lastFmConnecting.collectAsStateWithLifecycle()
    val scrobbler by viewModel.scrobbler.collectAsStateWithLifecycle()
    val discord by viewModel.discordPresenceEnabled.collectAsStateWithLifecycle()
    val spotify by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val spotifyCanvas by viewModel.spotifyCanvasEnabled.collectAsStateWithLifecycle()
    val preferSpotifyCanvas by viewModel.spotifyPreferCanvas.collectAsStateWithLifecycle()
    var sectionName by rememberSaveable { mutableStateOf(TvIntegrationsSection.ACCOUNTS.name) }
    val section = remember(sectionName) { TvIntegrationsSection.entries.firstOrNull { it.name == sectionName } ?: TvIntegrationsSection.ACCOUNTS }
    var keysDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var credentialKey by remember { mutableStateOf("") }
    var credentialSecret by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun confirm(title: String, action: () -> Unit) { confirmation = title to action }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) {
            notice = "This TV has no browser. Connect through a supported browser or restore an account backup."
        }
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportBackup(uri, BuildConfig.VERSION_NAME)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleRestorePicked(uri)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.handleCsvPicked(uri)
    }
    LaunchedEffect(authUrl) { authUrl?.let(::open) }
    LifecycleResumeEffect(Unit) { viewModel.onReturnedFromBrowser(); onPauseOrDispose { } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Accounts & Integrations",
            subtitle = "Streaming accounts, scrobblers, backups, and language",
        )
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            LazyColumn(
                modifier = Modifier.width(226.dp).fillMaxHeight().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                items(TvIntegrationsSection.entries, key = { it.name }) { candidate ->
                    TvSideNavButton(
                        label = candidate.label,
                        icon = candidate.icon,
                        selected = candidate == section,
                        onClick = { sectionName = candidate.name },
                    )
                }
            }
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                color = TvColors.Surface1.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp).focusRestorer(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.toastMessage?.let { message ->
                        item(key = "native_notice") { TvSettingRow(message, value = "Dismiss", onClick = viewModel::dismissToast) }
                    }
                    notice?.let { message ->
                        item(key = "notice") { TvSettingRow(message, value = "Dismiss", onClick = { notice = null }) }
                    }
                    when (section) {
                        TvIntegrationsSection.ACCOUNTS -> {
                            item(key = "services") { TvHeading("Streaming services") }
                            item(key = "youtube_account") {
                                TvSettingRow("YouTube Music", subtitle = "QR phone pairing or TV browser sign-in", value = "Manage", onClick = { onNavigate("tv_youtube_account") })
                            }
                            item(key = "soundcloud_account") {
                                TvSettingRow("SoundCloud", subtitle = "Stream your SoundCloud feed, likes & playlists", value = "Manage", onClick = { onNavigate(Screen.SoundCloudLogin.route) })
                            }
                            item(key = "spotify_account") {
                                TvSettingRow("Spotify", subtitle = if (spotify) "Connected" else "Import playlists and enable Canvas", value = if (spotify) "Connected" else "Connect", onClick = { onNavigate("tv_spotify_account") })
                            }
                            if (spotify) {
                                item(key = "spotify_sync") {
                                    TvSettingRow("Spotify playlist sync", checked = misc.spotifyPlaylistsSyncEnabled, onClick = { viewModel.setSpotifyPlaylistsSyncEnabled(!misc.spotifyPlaylistsSyncEnabled) })
                                }
                                item(key = "spotify_canvas") {
                                    TvSettingRow("Spotify Canvas", checked = spotifyCanvas, onClick = { viewModel.setSpotifyCanvasEnabled(!spotifyCanvas) })
                                }
                                item(key = "prefer_canvas") {
                                    TvSettingRow("Prefer Spotify Canvas", checked = preferSpotifyCanvas, onClick = { viewModel.setSpotifyPreferCanvas(!preferSpotifyCanvas) })
                                }
                                item(key = "disconnect_spotify") {
                                    TvSettingRow("Disconnect Spotify", value = "Disconnect", onClick = { confirm("Disconnect Spotify?", viewModel::disconnectSpotify) })
                                }
                            }
                            item(key = "lastfm_hdr") { TvHeading("Last.fm & presence") }
                            item(key = "lastfm_toggle") {
                                TvSettingRow(
                                    title = "Last.fm",
                                    subtitle = if (lastFmConnected) "Connected as ${session.username}" else "Optional account for stats and scrobbling",
                                    value = if (lastFmConnected) "Disconnect" else "Connect",
                                    onClick = {
                                        if (lastFmConnected) confirm("Disconnect Last.fm?", viewModel::disconnectLastFm)
                                        else viewModel.beginLastFmConnect()
                                    },
                                )
                            }
                            item(key = "lastfm_keys") {
                                TvSettingRow(
                                    title = if (hasKey) "Change Last.fm API credentials" else "Add Last.fm API credentials",
                                    value = "Configure",
                                    onClick = { keysDialog = true },
                                )
                            }
                            if (hasKey) {
                                item(key = "remove_lastfm_key") {
                                    TvSettingRow("Remove Last.fm API credentials", value = "Remove", onClick = { confirm("Remove Last.fm API credentials?", viewModel::clearApiKey) })
                                }
                            }
                            item(key = "lastfm_create") {
                                TvSettingRow("Create a Last.fm API key", subtitle = "Opens last.fm/api/account/create", value = "Open", onClick = { open("https://www.last.fm/api/account/create") })
                            }
                            if (authUrl != null || connecting) {
                                item(key = "pending_lastfm") {
                                    TvSettingRow(
                                        title = if (connecting) "Connecting Last.fm…" else "Approve Sonovo in the browser, then return here",
                                        value = "Cancel",
                                        onClick = viewModel::cancelLastFmConnect,
                                    )
                                }
                            }
                            item(key = "discord") {
                                TvSettingRow("Discord Rich Presence", checked = discord, onClick = { viewModel.setDiscordPresenceEnabled(!discord) })
                            }
                            item(key = "jam") {
                                TvSettingRow("Listen Together (Jam)", subtitle = "Host or join a live session", value = "Open", onClick = { onNavigate(Screen.Jam.createRoute()) })
                            }
                        }
                        TvIntegrationsSection.SCROBBLING -> {
                            item(key = "scrobble_hdr") { TvHeading("Scrobbling") }
                            item(key = "master") {
                                TvSettingRow("Scrobbling", checked = scrobbler.enabled, onClick = { viewModel.setScrobblerEnabled(!scrobbler.enabled) })
                            }
                            item(key = "now_playing") {
                                TvSettingRow("Submit Now Playing", checked = scrobbler.submitNowPlaying, onClick = { viewModel.setSubmitNowPlaying(!scrobbler.submitNowPlaying) })
                            }
                            item(key = "threshold") {
                                TvStepperRow(
                                    label = "Scrobble threshold",
                                    subtitle = "Percent of track played before scrobbling",
                                    valueText = "${scrobbler.scrobblePercent}%",
                                    canDecrease = scrobbler.scrobblePercent > 10,
                                    canIncrease = scrobbler.scrobblePercent < 95,
                                    onDecrease = { viewModel.setScrobblePercent(scrobbler.scrobblePercent - 5) },
                                    onIncrease = { viewModel.setScrobblePercent(scrobbler.scrobblePercent + 5) },
                                )
                            }
                            item(key = "notification_access") {
                                TvSettingRow("Android notification listener access", value = "Open", onClick = {
                                    try { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                                    catch (_: android.content.ActivityNotFoundException) { notice = "Notification listener settings are unavailable on this TV." }
                                })
                            }
                            item(key = "listenbrainz") { TvScrobblerAccount(ExtraService.LISTENBRAINZ, viewModel) }
                            item(key = "librefm") { TvScrobblerAccount(ExtraService.LIBREFM, viewModel) }
                        }
                        TvIntegrationsSection.YOUTUBE_SYNC -> item(key = "youtube_sync") { TvYouTubeSyncSettings(viewModel) }
                        TvIntegrationsSection.BACKUP -> {
                            item(key = "backup_hdr") { TvHeading("Backup & playlists") }
                            item(key = "backup_help") {
                                TvMessage("Backups contain account credentials and app preferences. Store them in a private location.")
                            }
                            item(key = "export") {
                                TvSettingRow("Export backup", subtitle = "Save accounts, playlists, and settings as JSON", value = "Export", onClick = {
                                    try { backup.launch("sonovo-backup.json") }
                                    catch (_: android.content.ActivityNotFoundException) { notice = "No document provider is installed. Install a compatible file manager to export a backup." }
                                })
                            }
                            item(key = "restore") {
                                TvSettingRow("Restore backup or playlist mirror", value = "Restore", onClick = {
                                    try { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                                    catch (_: android.content.ActivityNotFoundException) { notice = "No document provider is installed. Install a compatible file manager to restore a backup." }
                                })
                            }
                            item(key = "playlist_file") {
                                TvSettingRow("Import playlist file (CSV / M3U)", value = "Import", onClick = {
                                    try { importFile.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }
                                    catch (_: android.content.ActivityNotFoundException) { notice = "A file picker is unavailable on this TV." }
                                })
                            }
                            item(key = "playlist_links") {
                                TvSettingRow("Import playlist links", subtitle = "Spotify, Apple Music, or YouTube URLs", value = "Open", onClick = { onNavigate(Screen.ExternalPlaylistImport.route) })
                            }
                            item(key = "clear_all") {
                                TvSettingRow("Clear all app data", subtitle = "Removes local preferences, accounts, and playlists", value = "Reset", onClick = viewModel::requestClearAllData)
                            }
                        }
                        TvIntegrationsSection.LANGUAGE -> {
                            item(key = "lang_hdr") { TvHeading("Language & personalization") }
                            item(key = "language") {
                                TvSettingRow("App language", value = AppLanguage.fromTag(misc.appLanguageTag).nativeDisplayName(), onClick = { languageDialog = true })
                            }
                            item(key = "home_sections") {
                                TvSettingRow("Home sections", subtitle = "Pin, reorder, or hide shelves on Home", value = "Customize", onClick = { onNavigate(Screen.HomeSections.route) })
                            }
                            item(key = "excluded") {
                                TvSettingRow("Excluded songs", subtitle = "Restore songs hidden from recommendations", value = "Manage", onClick = { onNavigate(Screen.ExcludedSongs.route) })
                            }
                        }
                    }
                }
            }
        }
    }

    if (keysDialog) TvPlayerDialog("Last.fm API credentials", { keysDialog = false; credentialKey = ""; credentialSecret = "" }) {
        item { TvSecretInput("API key", credentialKey, { credentialKey = it }) }
        item { TvSecretInput("API secret", credentialSecret, { credentialSecret = it }) }
        item {
            TvPillButton("Save", {
                viewModel.saveApiCredentials(credentialKey, credentialSecret)
                credentialKey = ""; credentialSecret = ""; keysDialog = false
            }, style = TvPillStyle.Primary)
        }
    }
    if (state.showSessionKeyDialog) TvPlayerDialog("Enable Last.fm scrobbling", { viewModel.dismissSessionKeyDialog(); password = "" }) {
        item { TvSecretInput("Last.fm password", password, { password = it }) }
        if (!state.sessionKeyLoading) {
            item { TvPillButton("Connect", { viewModel.submitPassword(password); password = "" }, style = TvPillStyle.Primary) }
        }
        state.sessionKeyError?.let { error -> item { TvMessage(error) } }
    }
    if (languageDialog) TvPlayerDialog("App language", { languageDialog = false }) {
        items(AppLanguage.SELECTABLE, key = { it.tag }) { language ->
            TvSettingRow(language.nativeDisplayName(), onClick = { viewModel.setAppLanguage(language); languageDialog = false })
        }
    }
    confirmation?.let { (title, action) ->
        TvPlayerDialog(title, { confirmation = null }) {
            item { TvPillButton("Confirm", { action(); confirmation = null }, style = TvPillStyle.Wine) }
        }
    }
    if (state.showRestoreConfirm) TvPlayerDialog("Restore ${state.pendingRestorePlaylistCount ?: 0} playlists and preferences?", viewModel::dismissRestoreConfirm) {
        item { TvPillButton("Restore", { viewModel.confirmRestore { onNavigate(Screen.MainShell.route) } }, style = TvPillStyle.Primary) }
    }
    if (state.showClearAllConfirm) TvPlayerDialog("Clear all Sonovo app data?", viewModel::dismissClearAllConfirm) {
        item { TvMessage("This removes local app preferences, accounts and playlists.") }
        item { TvPillButton("Clear all data", { viewModel.confirmClearAllData { onNavigate(Screen.Login.route) } }, style = TvPillStyle.Wine) }
    }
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
            subtitle = if (account.connected) "Connected as ${account.user}" else "Disconnected",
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
    if (open) TvPlayerDialog(service.displayName, { open = false; secret = "" }) {
        if (service == ExtraService.LIBREFM) item { TvTextField(user, { user = it }, label = "Username") }
        item { TvSecretInput(if (service == ExtraService.LISTENBRAINZ) "User token" else "Password", secret, { secret = it }) }
        item { TvTextField(server, { server = it }, label = "Server (blank uses service default)") }
        item {
            TvPillButton("Connect", {
                if (service == ExtraService.LISTENBRAINZ) viewModel.connectListenBrainz(secret, server)
                else viewModel.connectLibreFm(user, secret, server)
                secret = ""; open = false
            }, style = TvPillStyle.Primary)
        }
    }
    if (disconnect) TvPlayerDialog("Disconnect ${service.displayName}?", { disconnect = false }) {
        item { TvPillButton("Disconnect", { viewModel.disconnectScrobbler(service); disconnect = false }, style = TvPillStyle.Wine) }
    }
}

@Composable
private fun TvYouTubeSyncSettings(viewModel: SettingsViewModel) {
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TvHeading("YouTube Music sync")
        TvMessage(if (connection.isConnected) "Connected as ${connection.accountName}" else "Connect YouTube Music in Accounts first.")
        TvSettingRow("Playlist sync", checked = sync, onClick = { viewModel.setYtSyncEnabled(!sync) })
        TvSettingRow("History sync", checked = history, onClick = { viewModel.setYtHistorySyncEnabled(!history) })
        TvSettingRow("Sync now", value = "Sync", onClick = viewModel::syncYouTubeNow)
        TvSettingRow("Choose playlists to sync", value = "Select", onClick = { selectSync = true })
        TvSettingRow("Visible account playlists", value = "Select", onClick = { selectVisibility = true })
        TvSettingRow("Switch YouTube channel", value = "Switch", onClick = { viewModel.loadYtChannels(); selectChannels = true })
    }
    if (selectSync) TvPlayerDialog("Playlist sync", { selectSync = false }) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Select all", { viewModel.selectAllPlaylistsForSync(true) }, style = TvPillStyle.Primary)
                TvPillButton("Select none", { viewModel.selectAllPlaylistsForSync(false) }, style = TvPillStyle.Ghost)
            }
        }
        items(playlists, key = { it.id }) { playlist ->
            val checked = synced == null || playlist.id in synced.orEmpty()
            TvSettingRow(playlist.title, checked = checked, onClick = { viewModel.togglePlaylistSync(playlist.id, !checked) })
        }
    }
    if (selectVisibility) TvPlayerDialog("Account library visibility", { selectVisibility = false }) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Show all", { viewModel.setAllYtLibraryPlaylistsVisible(true) }, style = TvPillStyle.Primary)
                TvPillButton("Hide all", { viewModel.setAllYtLibraryPlaylistsVisible(false) }, style = TvPillStyle.Ghost)
            }
        }
        items(remote, key = { it.id }) { playlist ->
            val visible = playlist.id !in hidden
            TvSettingRow(playlist.title, checked = visible, onClick = { viewModel.setYtLibraryPlaylistVisible(playlist.id, !visible) })
        }
    }
    if (selectChannels) TvPlayerDialog("YouTube channel", { selectChannels = false }) {
        if (loading) item { TvMessage("Loading channels…") }
        itemsIndexed(channels, key = { index, channel -> "$index:${channel.channelId}:${channel.pageId}" }) { _, channel ->
            TvSettingRow(
                title = channel.accountName,
                value = if (channel.isActive) "Active" else "Switch",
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
            title = "Import Playlists",
            subtitle = "Bring playlists from Spotify, Apple Music, YouTube, or CSV files",
            actions = {
                TvPillButton("YouTube / File", { onNavigate(Screen.YouTubeImport.route) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.PlaylistAdd)
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                            TvPillButton("Close preview", viewModel::clearPreview, style = TvPillStyle.Ghost)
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
                            TvPillButton("Liked songs", viewModel::selectLikedSongs, style = TvPillStyle.Ghost)
                            TvIconCircleButton(Icons.Rounded.Refresh, "Refresh Spotify playlists", viewModel::loadUserPlaylists, size = 40.dp)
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
            title = "YouTube & File Import",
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
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                            TvPillButton("Refresh library", { viewModel.loadLibrary(true) }, style = TvPillStyle.Ghost, icon = Icons.Rounded.Refresh)
                            TvPillButton("Select all", { viewModel.selectAll(true) }, style = TvPillStyle.Ghost)
                            TvPillButton("Select none", { viewModel.selectAll(false) }, style = TvPillStyle.Ghost)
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
                            TvPillButton("Close", viewModel::dismissPreview, style = TvPillStyle.Ghost)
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
