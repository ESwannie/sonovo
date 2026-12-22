@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
        TvScreenHeader("Automix and crossfade")
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Left Pane: Controls
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight().focusRestorer(),
                contentPadding = TvListPadding,
            ) {
                item {
                    TvSettingRow(
                        title = "Automix",
                        subtitle = "Matches the beat between songs",
                        checked = mix.autoMixEnabled,
                        onClick = { viewModel.setAutoMix(!mix.autoMixEnabled) },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Blend length",
                        value = if (mix.durationMode == TransitionDurationMode.AUTO) "Automatic" else "Manual",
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
                            label = "Target length",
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
                        title = "Smooth tone changes",
                        checked = mix.spectralFilterSweepsEnabled,
                        onClick = { viewModel.setSweeps(!mix.spectralFilterSweepsEnabled) },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Performance",
                        value = mix.thermalProfile.tvLabel(),
                        onClick = { viewModel.setThermalProfile(nextEnum(mix.thermalProfile, ThermalProfile.entries)) },
                    )
                }
                item {
                    TvSettingRow(
                        title = "Simple crossfade",
                        subtitle = "Used when Automix is off",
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

            LazyColumn(Modifier.weight(0.8f).fillMaxHeight(), contentPadding = TvListPadding) {
                item { TvMixTelemetry(playerViewModel.player) }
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
        TvHeading("Next blend")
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
            TvMessage("Queue two songs to see the next blend here.")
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
