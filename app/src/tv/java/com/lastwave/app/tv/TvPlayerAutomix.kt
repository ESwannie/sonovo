@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.automix.api.BlendPhase
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.playback.automix.api.ThermalProfile
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.automix.AutoMixDeckView
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample

@Composable
fun TvAutomixScreen(onNavigate: (String) -> Unit, viewModel: TvPlayerViewModel = hiltViewModel()) {
    val playerViewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel()
    val mix by viewModel.autoMix.collectAsStateWithLifecycle()
    val settings by playerViewModel.settings.collectAsStateWithLifecycle()
    val error by viewModel.message.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Automix & Crossfade",
            subtitle = "Beat-matched DJ blends, spectral sweeps, and live transition telemetry",
            actions = {
                TvPillButton("Player", { onNavigate("tv_player") }, style = TvPillStyle.Primary, icon = Icons.Rounded.GraphicEq)
            },
        )
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Left Pane: Controls
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            ) {
                item {
                    TvSettingRow(
                        title = "Automix",
                        subtitle = "Beat-match and blend consecutive tracks",
                        checked = mix.autoMixEnabled,
                        onClick = { viewModel.setAutoMix(!mix.autoMixEnabled) },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Transition duration mode",
                        value = if (mix.durationMode == TransitionDurationMode.AUTO) "Auto" else "Manual",
                        onClick = {
                            viewModel.setDurationMode(
                                if (mix.durationMode == TransitionDurationMode.AUTO) TransitionDurationMode.MANUAL else TransitionDurationMode.AUTO,
                            )
                        },
                    )
                }
                if (mix.durationMode == TransitionDurationMode.MANUAL) {
                    item {
                        TvStepperRow(
                            label = "Target transition",
                            subtitle = "12s to 30s overlap",
                            valueText = "${mix.targetDurationSeconds}s",
                            canDecrease = mix.targetDurationSeconds > 12,
                            canIncrease = mix.targetDurationSeconds < 30,
                            onDecrease = { viewModel.setDuration((mix.targetDurationSeconds - 1).coerceAtLeast(12)) },
                            onIncrease = { viewModel.setDuration((mix.targetDurationSeconds + 1).coerceAtMost(30)) },
                        )
                    }
                }
                item {
                    TvSettingRow(
                        title = "Spectral filter sweeps",
                        subtitle = "Smooth EQ frequency handoff during blends",
                        checked = mix.spectralFilterSweepsEnabled,
                        onClick = { viewModel.setSweeps(!mix.spectralFilterSweepsEnabled) },
                    )
                }
                item { TvHeading("Thermal profile") }
                item {
                    TvChipBar(
                        options = ThermalProfile.entries,
                        selected = mix.thermalProfile,
                        onSelect = viewModel::setThermalProfile,
                        label = { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Standard crossfade",
                        subtitle = "Simple fade when Automix is off",
                        checked = settings.crossfadeEnabled,
                        onClick = { viewModel.setCrossfade(!settings.crossfadeEnabled) },
                    )
                }
                if (settings.crossfadeEnabled) {
                    item {
                        TvStepperRow(
                            label = "Crossfade length",
                            valueText = "${settings.crossfadeSeconds}s",
                            canDecrease = settings.crossfadeSeconds > 1,
                            canIncrease = settings.crossfadeSeconds < 12,
                            onDecrease = { viewModel.setCrossfadeSeconds((settings.crossfadeSeconds - 1).coerceAtLeast(1)) },
                            onIncrease = { viewModel.setCrossfadeSeconds((settings.crossfadeSeconds + 1).coerceAtMost(12)) },
                        )
                    }
                }
                error?.let { item { TvMessage(it) } }
            }

            // Right Pane: Live Transition Deck Telemetry
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                color = TvColors.Surface1.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { TvMixTelemetry(playerViewModel.player) }
                }
            }
        }
    }
}

@Composable
@OptIn(FlowPreview::class)
private fun TvMixTelemetry(player: MusicPlayer) {
    val telemetryFlow = remember(player) { player.state.map { it.deckBlendTelemetry }.distinctUntilChanged().sample(100L) }
    val telemetry by telemetryFlow.collectAsStateWithLifecycle(initialValue = DeckBlendTelemetry.IDLE)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Live transition")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvStatCard(
                label = "Phase",
                value = telemetry.phase.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase),
                modifier = Modifier.weight(1f),
            )
            TvStatCard(
                label = "Style",
                value = telemetry.activeTransitionStyle.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase),
                modifier = Modifier.weight(1f),
            )
        }
        val meta = listOfNotNull(
            telemetry.syncedBpm?.let { "Tempo: %.1f BPM".format(it) },
            telemetry.harmonicKeyPair?.let { "Key: $it" },
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.titleMedium, color = TvColors.Soft)
        }
        telemetry.incomingTrackPreview?.let { incoming ->
            Text("Incoming: ${incoming.title} · ${incoming.artist}", style = MaterialTheme.typography.bodyLarge, color = TvColors.Cream)
        }
        if (telemetry.isArmedOrBlending) {
            LinearProgressIndicator(
                progress = { telemetry.clampedProgress },
                modifier = Modifier.fillMaxWidth(),
                color = TvColors.WineHi,
                trackColor = TvColors.Surface2,
            )
            Text(
                text = "Vocal protection: ${if (telemetry.isVocalProtected) "Active" else "Inactive"}",
                style = MaterialTheme.typography.bodyMedium,
                color = TvColors.Soft,
            )
        }
        val view = telemetry.view
        if (view != null) {
            TvMixDecks(player, telemetry)
        } else if (telemetry.phase == BlendPhase.IDLE) {
            TvMessage("Queue two songs to see the engine's next beat-matched transition here.")
        }
    }
}

@Composable
private fun TvMixDecks(player: MusicPlayer, telemetry: DeckBlendTelemetry) {
    val view = telemetry.view ?: return
    val progress by player.progressState.collectAsStateWithLifecycle()
    val head = when (telemetry.phase) {
        BlendPhase.BLENDING -> view.cueOutMs + telemetry.clampedProgress * view.overlapMs.toDouble()
        BlendPhase.MIX_COMPLETED -> (view.cueOutMs + view.overlapMs).toDouble()
        else -> progress.positionMs.toDouble()
    }
    AutoMixDeckView(view, head, Modifier.fillMaxWidth().height(260.dp))
}
