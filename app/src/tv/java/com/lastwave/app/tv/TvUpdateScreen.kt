package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvUpdateScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val info by viewModel.updateInfo.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = TvColors.Surface1.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, TvColors.Hairline),
            shadowElevation = 18.dp,
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().heightIn(max = 460.dp),
        ) {
            LazyColumn(
                modifier = Modifier.padding(30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(4.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = TvColors.WineHi, modifier = Modifier.size(28.dp))
                        Text(
                            text = "SONOVO FOR GOOGLE TV",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            letterSpacing = 1.6.sp,
                            color = TvColors.WineText,
                        )
                    }
                }
                item { Text("App Updates", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream) }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvStatCard("Installed", "v${info.currentVersion}", modifier = Modifier.weight(1f))
                        TvStatCard("Latest Release", if (info.latestVersion.isNotBlank()) "v${info.latestVersion}" else "Not checked", modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPillButton(
                            label = if (info.isChecking) "Checking…" else "Check for Updates",
                            onClick = viewModel::checkForUpdates,
                            style = TvPillStyle.Primary,
                            icon = Icons.Rounded.Refresh,
                        )
                        if (info.isUpdateAvailable && !info.isInstalling && info.downloadProgress == null && info.downloadFileName != null) {
                            TvPillButton(
                                label = if (info.readyToInstall) "Install Update" else "Download & Install",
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
                            TvPillButton("Cancel Download", viewModel.appUpdateManager::cancelDownload, style = TvPillStyle.Ghost)
                        }
                    }
                }
                if (info.isInstalling) item { TvMessage("Installing TV update…") }
                if (info.isUpdateAvailable && info.downloadFileName == null && !info.isInstalling && info.downloadProgress == null) {
                    item { TvMessage("This release has no TV APK. Your current TV installation will be kept.") }
                }
                if (info.releaseNotes.isNotBlank()) {
                    item { Text(info.releaseNotes, style = MaterialTheme.typography.bodyMedium, color = TvColors.Soft) }
                }
            }
        }
    }
}
