package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvUpdateScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val info by viewModel.updateInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        TvScreenHeader("App updates")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = TvListPadding) {
            item {
                Column(Modifier.padding(horizontal = TvGutter), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("You have version ${info.currentVersion}", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                    Text(
                        if (info.latestVersion.isBlank()) "Checks the Sonovo releases page for a newer TV version." else "The newest release is ${info.latestVersion}.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TvColors.Soft,
                    )
                }
            }
            item {
                Row(Modifier.padding(horizontal = TvGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvPillButton(
                        label = if (info.isChecking) "Checking…" else "Check for updates",
                        onClick = viewModel::checkForUpdates,
                        style = TvPillStyle.Primary,
                        icon = Icons.Rounded.Refresh,
                    )
                    if (info.isUpdateAvailable && !info.isInstalling && info.downloadProgress == null && info.downloadFileName != null) {
                        TvPillButton(
                            label = if (info.readyToInstall) "Install update" else "Download and install",
                            onClick = { viewModel.appUpdateManager.startUpdate(context) },
                            style = TvPillStyle.Wine,
                            icon = Icons.Rounded.Download,
                        )
                    }
                }
            }
            info.message?.let { item { TvMessage(it) } }
            info.installError?.let { item { TvMessage(it) } }
            info.downloadProgress?.let { progress ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Downloading TV update: $progress%", style = MaterialTheme.typography.titleMedium, color = TvColors.Cream)
                        LinearProgressIndicator(
                            progress = { (progress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = TvColors.WineHi,
                            trackColor = TvColors.Surface2,
                        )
                        TvPillButton("Cancel download", viewModel.appUpdateManager::cancelDownload, style = TvPillStyle.Ghost)
                    }
                }
            }
            if (info.isInstalling) item { TvMessage("Installing TV update…") }
            if (info.isUpdateAvailable && info.downloadFileName == null && !info.isInstalling && info.downloadProgress == null) {
                item { TvMessage("This release has no TV version, so nothing changes.") }
            }
        }
    }
}
