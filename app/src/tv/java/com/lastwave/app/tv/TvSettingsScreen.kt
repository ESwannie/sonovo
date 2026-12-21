@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

internal data class TvPreference(val title: String, val value: String, val change: () -> Unit)

private enum class TvSettingsCategory(val label: String, val icon: ImageVector) {
    ACCOUNT("Account & Phone Pair", Icons.Rounded.QrCode2),
    AUDIO("Audio & AutoEQ", Icons.Rounded.Equalizer),
    PLAYBACK("Playback & Automix", Icons.Rounded.Tune),
    APPEARANCE("Appearance", Icons.Rounded.Palette),
    DOWNLOADS("Downloads & Storage", Icons.Rounded.Download),
    ABOUT("About & Updates", Icons.Rounded.Info),
}

private fun TvPreference.category(): TvSettingsCategory {
    val t = title.lowercase()
    return when {
        "spotify" in t || "youtube" in t || "recommendation" in t -> TvSettingsCategory.ACCOUNT
        "quality" in t && "download" in t -> TvSettingsCategory.DOWNLOADS
        "download" in t -> TvSettingsCategory.DOWNLOADS
        "clarity" in t || "streaming" in t || "hi res" in t || "haptics" in t || "system effects" in t || "equalizer" in t || "auto eq" in t -> TvSettingsCategory.AUDIO
        "theme" in t || "accent" in t || "amoled" in t || "font" in t || "nav bar" in t || "seekbar" in t || "background" in t || "monet" in t || "canvas" in t || "dynamic now playing" in t || "button now playing" in t -> TvSettingsCategory.APPEARANCE
        else -> TvSettingsCategory.PLAYBACK
    }
}

@Composable
internal fun TvSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val ytSync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val historySync by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var categoryName by rememberSaveable { mutableStateOf(TvSettingsCategory.ACCOUNT.name) }
    val selectedCategory = remember(categoryName) {
        TvSettingsCategory.entries.firstOrNull { it.name == categoryName } ?: TvSettingsCategory.ACCOUNT
    }
    var query by rememberSaveable { mutableStateOf("") }
    var reporting by remember { mutableStateOf(SentryReporting.isEnabled(context)) }

    val allPreferences = tvPreferences(misc, viewModel) + listOf(
        TvPreference("Theme", theme.themeMode.name) { viewModel.setThemeMode(nextEnum(theme.themeMode, ThemeMode.entries)) },
        TvPreference("Accent", theme.mode.name) { viewModel.setAccentMode(nextEnum(theme.mode, AccentMode.entries)) },
        TvPreference("LastWave theme", enabled(theme.isLastWaveTheme)) { viewModel.setLastWaveTheme(!theme.isLastWaveTheme) },
        TvPreference("AMOLED", enabled(theme.amoled)) { viewModel.setAmoled(!theme.amoled) },
        TvPreference("YouTube playlist sync", enabled(ytSync)) { viewModel.setYtSyncEnabled(!ytSync) },
        TvPreference("YouTube history sync", enabled(historySync)) { viewModel.setYtHistorySyncEnabled(!historySync) },
        TvPreference("Equalizer", enabled(eq.enabled)) { viewModel.setEqualizerEnabled(!eq.enabled) },
    )

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Header + compact setting search box
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = TvColors.Cream,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter settings…", color = TvColors.Muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TvColors.Soft) },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TvColors.SurfaceTranslucent,
                    unfocusedContainerColor = TvColors.SurfaceCard,
                    focusedBorderColor = TvColors.Cream,
                    unfocusedBorderColor = TvColors.Hairline,
                    focusedTextColor = TvColors.Cream,
                    unfocusedTextColor = TvColors.Cream,
                ),
                modifier = Modifier.width(300.dp),
            )
        }

        // 2-Pane Master-Detail Body
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Left Category Rail (260.dp)
            LazyColumn(
                modifier = Modifier.width(260.dp).fillMaxHeight().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TvSettingsCategory.entries, key = { it.name }) { category ->
                    TvSettingsCategoryItem(
                        category = category,
                        selected = query.isBlank() && selectedCategory == category,
                        onClick = {
                            query = ""
                            categoryName = category.name
                        },
                    )
                }
            }

            // Right Detail Pane
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                color = TvColors.Surface1.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp).focusRestorer(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (query.isNotBlank()) {
                        item(key = "search_header") {
                            TvHeading("Matching \"$query\"")
                        }
                        val matches = allPreferences.filter { it.title.contains(query, ignoreCase = true) }
                        if (matches.isEmpty()) {
                            item(key = "no_matches") { TvMessage("No settings match \"$query\".") }
                        } else {
                            items(matches, key = { "match:${it.title}" }) { pref ->
                                TvPreferenceSettingRow(pref)
                            }
                        }
                    } else {
                        item(key = "cat_header:${selectedCategory.name}") {
                            TvHeading(selectedCategory.label)
                        }
                        when (selectedCategory) {
                            TvSettingsCategory.ACCOUNT -> {
                                item(key = "yt_acct") {
                                    TvSettingRow(
                                        title = "YouTube Music & Phone Pair",
                                        subtitle = "Scan QR code with Sonovo on your phone or sign in via TV browser",
                                        value = "Connect",
                                        onClick = { onNavigate("tv_youtube_account") },
                                    )
                                }
                                item(key = "sp_acct") {
                                    TvSettingRow(
                                        title = "Spotify Account",
                                        subtitle = "Import playlists and enable Spotify Canvas",
                                        value = "Manage",
                                        onClick = { onNavigate("tv_spotify_account") },
                                    )
                                }
                                item(key = "integrations") {
                                    TvSettingRow(
                                        title = "Accounts, Backup & Integrations",
                                        subtitle = "Last.fm, ListenBrainz, Discord RPC, backups, and advanced settings",
                                        value = "Open",
                                        onClick = { onNavigate("tv_native_settings") },
                                    )
                                }
                            }
                            TvSettingsCategory.AUDIO -> {
                                item(key = "audio_detail") {
                                    TvSettingRow(
                                        title = "AutoEQ & Parametric Equalizer",
                                        subtitle = "Headphone target curves, manual PEQ bands, and DSP",
                                        value = "Open",
                                        onClick = { onNavigate("tv_audio_settings") },
                                    )
                                }
                            }
                            TvSettingsCategory.PLAYBACK -> {
                                item(key = "automix_detail") {
                                    TvSettingRow(
                                        title = "Automix Transitions",
                                        subtitle = "DJ-style beat-matched blends between songs",
                                        value = "Open",
                                        onClick = { onNavigate("tv_automix") },
                                    )
                                }
                            }
                            TvSettingsCategory.APPEARANCE -> {
                                item(key = "home_sections") {
                                    TvSettingRow(
                                        title = "Home Sections",
                                        subtitle = "Pin, reorder, or hide shelves on the Home screen",
                                        value = "Customize",
                                        onClick = { onNavigate(Screen.HomeSections.route) },
                                    )
                                }
                                item(key = "excluded_songs") {
                                    TvSettingRow(
                                        title = "Excluded Recommendations",
                                        subtitle = "Manage songs hidden from recommendations",
                                        value = "Manage",
                                        onClick = { onNavigate(Screen.ExcludedSongs.route) },
                                    )
                                }
                            }
                            TvSettingsCategory.DOWNLOADS -> {
                                item(key = "downloads_nav") {
                                    TvSettingRow(
                                        title = "Downloads",
                                        subtitle = "View and play offline songs",
                                        value = "Open",
                                        onClick = { onNavigate(Screen.Downloads.route) },
                                    )
                                }
                                item(key = "storage_nav") {
                                    TvSettingRow(
                                        title = "Storage & Cache",
                                        subtitle = "Inspect offline files and clear audio/image cache",
                                        value = "Manage",
                                        onClick = { onNavigate(Screen.Storage.route) },
                                    )
                                }
                                item(key = "permissions_nav") {
                                    TvSettingRow(
                                        title = "Permissions",
                                        subtitle = "Local audio, notifications, and microphone access",
                                        value = "Review",
                                        onClick = { onNavigate("tv_permissions") },
                                    )
                                }
                            }
                            TvSettingsCategory.ABOUT -> {
                                item(key = "app_version") {
                                    TvSettingRow(
                                        title = "Sonovo for Google TV",
                                        subtitle = "10-Foot Living Room Edition",
                                        value = "v${BuildConfig.VERSION_NAME}",
                                        onClick = { onNavigate("tv_updates") },
                                    )
                                }
                                item(key = "updates_nav") {
                                    TvSettingRow(
                                        title = "TV App Updates",
                                        subtitle = "Check GitHub releases for newer TV builds",
                                        value = "Check",
                                        onClick = { onNavigate("tv_updates") },
                                    )
                                }
                                item(key = "crash_reporting") {
                                    TvSettingRow(
                                        title = "Crash Reporting",
                                        subtitle = "Send anonymous crash diagnostics to improve stability",
                                        checked = reporting,
                                        onClick = {
                                            reporting = !reporting
                                            SentryReporting.setEnabled(context, reporting)
                                        },
                                    )
                                }
                                item(key = "stats_nav") {
                                    TvSettingRow(
                                        title = "Listening Stats",
                                        subtitle = "Top artists, songs, and playback milestones",
                                        value = "View",
                                        onClick = { onNavigate(Screen.ListeningStats.route) },
                                    )
                                }
                                item(key = "history_nav") {
                                    TvSettingRow(
                                        title = "Listening History",
                                        subtitle = "Recently played songs across sessions",
                                        value = "View",
                                        onClick = { onNavigate("tv_history") },
                                    )
                                }
                                item(key = "advanced_nav") {
                                    TvSettingRow(
                                        title = "Advanced Settings & Integrations",
                                        subtitle = "Language, Last.fm, backups, and diagnostics",
                                        value = "Open",
                                        onClick = { onNavigate("tv_native_settings") },
                                    )
                                }
                            }
                        }

                        val categoryPrefs = allPreferences.filter { it.category() == selectedCategory }
                        items(categoryPrefs, key = { "pref:${it.title}" }) { pref ->
                            TvPreferenceSettingRow(pref)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPreferenceSettingRow(pref: TvPreference) {
    val isToggle = pref.value == "On" || pref.value == "Off"
    TvSettingRow(
        title = pref.title,
        value = if (isToggle) null else pref.value,
        checked = if (isToggle) pref.value == "On" else null,
        onClick = pref.change,
    )
}

@Composable
private fun TvSettingsCategoryItem(
    category: TvSettingsCategory,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(130), label = "catScale")
    val shape = RoundedCornerShape(15.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = when {
            focused -> TvColors.Cream
            selected -> TvColors.WineSoft
            else -> TvColors.SurfaceCard
        },
        contentColor = when {
            focused -> TvColors.Obsidian
            selected -> TvColors.Cream
            else -> TvColors.Soft
        },
        border = BorderStroke(
            width = 2.dp,
            color = when {
                focused -> Color.White
                selected -> TvColors.WineBorder
                else -> Color.Transparent
            },
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(category.icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = category.label,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun enabled(value: Boolean): String = if (value) "On" else "Off"
internal fun <T> nextEnum(value: T, values: List<T>): T = values[(values.indexOf(value) + 1).mod(values.size)]

@Composable
internal fun TvPermissionsScreen() {
    val context = LocalContext.current
    val request = LocalTvRequestPermission.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val permissions = listOfNotNull(
        "Local audio and download restore" to TrackDownloadManager.getRequiredAudioPermission(),
        if (Build.VERSION.SDK_INT >= 33) "Notifications" to Manifest.permission.POST_NOTIFICATIONS else null,
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) "Microphone for recognition" to Manifest.permission.RECORD_AUDIO else null,
    )
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { TvHeading("Permissions") }
        item {
            Text(
                text = "Streaming uses the network and foreground media service without a storage or microphone grant. Grant local audio access to scan device files. Notification access is optional.",
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Soft,
            )
        }
        items(permissions, key = { it.second }) { (label, permission) ->
            val granted = remember(refresh, permission) { ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED }
            TvSettingRow(
                title = label,
                value = if (granted) "Granted" else "Request",
                onClick = { request(permission); refresh++ },
            )
        }
    }
}
