package com.lastwave.app.tv

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.BuildConfig
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.*
import com.lastwave.app.diagnostics.SentryReporting
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel

private val TvSettingsGroups = listOf("Accounts", "Sound", "Playback", "Look", "Storage", "About")

@Composable
internal fun TvSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    val mix by viewModel.autoMixSettings.collectAsStateWithLifecycle()
    val youTube by viewModel.ytConnection.collectAsStateWithLifecycle()
    val spotify by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val soundCloud by viewModel.soundCloudConnection.collectAsStateWithLifecycle()
    val lastFm by viewModel.isLastFmConnected.collectAsStateWithLifecycle()
    val ytSync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val discord by viewModel.discordPresenceEnabled.collectAsStateWithLifecycle()
    val downloadBytes by viewModel.downloadTotalBytes.collectAsStateWithLifecycle()
    var reporting by remember { mutableStateOf(SentryReporting.isEnabled(context)) }
    var group by rememberSaveable { mutableStateOf(TvSettingsGroups.first()) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }

    fun link(title: String, route: String, value: String? = null, subtitle: String? = null) =
        TvPreference(title, value, subtitle = subtitle) { onNavigate(route) }
    fun connected(value: Boolean) = if (value) "Connected" else "Not connected"

    val preferences: Map<String, List<TvPreference>> = mapOf(
        "Accounts" to listOf(
            link("YouTube Music", "tv_youtube_account", connected(youTube.isConnected)),
            link("Spotify", "tv_spotify_account", connected(spotify)),
            link("SoundCloud", Screen.SoundCloudLogin.route, connected(soundCloud.isConnected)),
            link("Last.fm and scrobbling", "tv_scrobbling", connected(lastFm)),
            link("YouTube sync", "tv_youtube_sync", if (ytSync) "On" else "Off"),
            TvPreference("Discord status", checked = discord) { viewModel.setDiscordPresenceEnabled(!discord) },
            link("Backup and restore", "tv_backup"),
        ),
        "Sound" to buildList {
            add(link("Equaliser", "tv_audio_settings", if (eq.enabled) "On" else "Off"))
            addAll(tvSoundPreferences(misc, loudness, viewModel))
            if (viewModel.isDeviceHapticsCapable) addAll(tvHapticPreferences(misc, viewModel))
        },
        "Playback" to listOf(link("Automix and crossfade", "tv_automix", if (mix.autoMixEnabled) "On" else "Off")) +
            tvPlaybackPreferences(misc, viewModel),
        "Look" to tvLookPreferences(misc, viewModel) +
            link("Home rows", Screen.HomeSections.route, subtitle = "Choose, pin and reorder"),
        "Storage" to listOf(link("Storage and cache", Screen.Storage.route, "${Formatter.formatFileSize(context, downloadBytes ?: 0L)} downloaded")) +
            tvDownloadPreferences(misc, viewModel) +
            link("Hidden songs", Screen.ExcludedSongs.route, state.recommendationExclusionCount.takeIf { it > 0 }?.toString()) +
            link("Permissions", "tv_permissions"),
        "About" to listOf(
            link("Sonovo for Google TV", "tv_updates", "Version ${BuildConfig.VERSION_NAME}", "Check for updates"),
            TvPreference("Send crash reports", checked = reporting) {
                reporting = !reporting
                SentryReporting.setEnabled(context, reporting)
            },
            TvPreference("Clear all app data") { viewModel.requestClearAllData() },
        ),
    )

    BackHandler(searching) { searching = false; query = "" }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Settings") {
            TvIconCircleButton(
                icon = if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                contentDescription = if (searching) "Close search" else "Find a setting",
                onClick = { searching = !searching; query = "" },
            )
        }
        if (searching) {
            TvTextField(query, { query = it }, label = "Find a setting", searchIcon = true)
            LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
                val matches = preferences.flatMap { (name, rows) -> rows.map { name to it } }
                    .filter { query.isNotBlank() && it.second.title.contains(query.trim(), ignoreCase = true) }
                if (query.isNotBlank() && matches.isEmpty()) item { TvMessage("No setting called \"$query\".") }
                items(matches, key = { it.second.title }) { (name, row) -> TvPreferenceRow(row, name) { picking = row.title } }
            }
        } else {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.width(168.dp).focusRestorer()) {
                    TvSettingsGroups.forEach { name -> TvSettingsGroupItem(name, name == group) { group = name } }
                }
                key(group) {
                    // Always enter at the top: the nearest row beside "About" is "Clear all app data".
                    val firstRow = remember { FocusRequester() }
                    var moreOpen by rememberSaveable { mutableStateOf(false) }
                    val (more, main) = preferences.getValue(group).partition { it.title in TvMoreOptions }
                    LazyColumn(Modifier.weight(1f).focusRestorer(firstRow), contentPadding = TvListPadding) {
                        itemsIndexed(main, key = { _, row -> row.title }) { index, row ->
                            TvPreferenceRow(row, row.subtitle, if (index == 0) Modifier.focusRequester(firstRow) else Modifier) { picking = row.title }
                        }
                        if (more.isNotEmpty()) item(key = "More options") {
                            TvSettingRow("More options", { moreOpen = !moreOpen }, icon = if (moreOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore)
                        }
                        if (moreOpen) items(more, key = { it.title }) { row ->
                            TvPreferenceRow(row, row.subtitle) { picking = row.title }
                        }
                    }
                }
            }
        }
    }

    preferences.values.flatten().firstOrNull { it.title == picking }?.let { row ->
        TvSlideOverDrawer(row.title, { picking = null }) {
            items(row.options, key = { it.label }) { option ->
                CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = option.font ?: LocalTextStyle.current.fontFamily)) {
                    TvSettingRow(option.label, { option.select(); picking = null }, value = if (option.selected) "In use" else null)
                }
            }
        }
    }
    if (state.showClearAllConfirm) TvConfirmDrawer(
        title = "Clear all app data?",
        message = "This removes your settings, sign-ins and playlists from this TV. It can't be undone.",
        confirmLabel = "Clear everything",
        onConfirm = { viewModel.confirmClearAllData { onNavigate(Screen.Login.route) } },
        onDismiss = viewModel::dismissClearAllConfirm,
    )
}

@Composable
private fun TvPreferenceRow(row: TvPreference, subtitle: String?, modifier: Modifier = Modifier, onPick: () -> Unit) {
    TvSettingRow(row.title, if (row.options.isEmpty()) row.onClick else onPick, modifier, subtitle = subtitle, value = row.value, checked = row.checked)
}

@Composable
private fun TvSettingsGroupItem(label: String, selected: Boolean, onClick: () -> Unit) {
    TvFocusableSurface(
        identity = "group:$label",
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        contentColor = if (selected) TvColors.Cream else TvColors.Muted,
    ) { focused ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            if (selected && !focused) Box(Modifier.size(3.dp, 18.dp).background(TvColors.WineHi))
            Text(label, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp))
        }
    }
}

@Composable
internal fun TvPermissionsScreen() {
    val context = LocalContext.current
    val request = LocalTvRequestPermission.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val permissions = listOfNotNull(
        "Music files on this TV" to TrackDownloadManager.getRequiredAudioPermission(),
        if (Build.VERSION.SDK_INT >= 33) "Notifications" to Manifest.permission.POST_NOTIFICATIONS else null,
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) "Microphone, to identify songs" to Manifest.permission.RECORD_AUDIO else null,
    )
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Permissions", subtitle = "All optional. Streaming works without them.")
        LazyColumn(contentPadding = TvListPadding) {
            items(permissions, key = { it.second }) { (label, permission) ->
                val granted = remember(refresh, permission) { ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED }
                TvSettingRow(
                    title = label,
                    value = if (granted) "Allowed" else "Allow",
                    onClick = { request(permission); refresh++ },
                )
            }
        }
    }
}
