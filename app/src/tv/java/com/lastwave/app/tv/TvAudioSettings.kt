@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.autoeq.AutoEqTargets
import com.lastwave.app.data.autoeq.PeqFilterType
import com.lastwave.app.data.autoeq.PeqSettings
import com.lastwave.app.data.local.EQ_BAND_FREQS_HZ
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPresets
import com.lastwave.app.data.local.MAX_USER_EQ_PRESETS
import com.lastwave.app.data.local.eqBandLabel
import com.lastwave.app.data.local.eqPresetNameProblem
import com.lastwave.app.playback.LoudnessMode
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.autoeq.AutoEqViewModel
import com.lastwave.app.util.FileExportHelper

private enum class TvEqPresetAction { SAVE, RENAME, DELETE }

private enum class TvAudioSection(val label: String, val icon: ImageVector) {
    OUTPUT("Audio Output", Icons.Rounded.Speaker),
    EQ("15-Band EQ", Icons.Rounded.Equalizer),
    AUTOEQ("AutoEQ", Icons.Rounded.Headphones),
    PEQ("Parametric EQ", Icons.Rounded.GraphicEq),
}

@Composable
fun TvAudioSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    var sectionName by rememberSaveable { mutableStateOf(TvAudioSection.OUTPUT.name) }
    val section = remember(sectionName) { TvAudioSection.entries.firstOrNull { it.name == sectionName } ?: TvAudioSection.OUTPUT }
    val outputTab = remember { FocusRequester() }
    BackHandler(section != TvAudioSection.OUTPUT) {
        sectionName = TvAudioSection.OUTPUT.name
        runCatching { outputTab.requestFocus() }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Audio & Equalizer",
            subtitle = "DSP clarity, loudness normalization, 15-band EQ, AutoEQ, and parametric filters",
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
                items(TvAudioSection.entries, key = { it.name }) { candidate ->
                    TvSideNavButton(
                        label = candidate.label,
                        icon = candidate.icon,
                        selected = candidate == section,
                        onClick = { sectionName = candidate.name },
                        modifier = if (candidate == TvAudioSection.OUTPUT) Modifier.focusRequester(outputTab) else Modifier,
                    )
                }
            }
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(22.dp),
                color = TvColors.Surface1.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) {
                Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    when (section) {
                        TvAudioSection.OUTPUT -> TvAudioOutputPanel(viewModel, onNavigate)
                        TvAudioSection.EQ -> TvGraphicEqualizer(viewModel)
                        TvAudioSection.AUTOEQ -> TvAutoEqPanel()
                        TvAudioSection.PEQ -> TvParametricEqPanel()
                    }
                }
            }
        }
    }
}

@Composable
private fun TvAudioOutputPanel(viewModel: SettingsViewModel, onNavigate: (String) -> Unit) {
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val clarityNames = listOf("Reference", "Speaker", "Headphone", "DAC")
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item { TvHeading("Audio output") }
        item {
            TvSettingRow(
                title = "Studio Master clarity",
                checked = misc.isStudioMasterClarityEnabled,
                onClick = { viewModel.setStudioMasterClarity(!misc.isStudioMasterClarityEnabled) },
            )
        }
        item {
            TvSettingRow(
                title = "Clarity preset",
                value = clarityNames[misc.clarityPreset.coerceIn(0, 3)],
                onClick = { viewModel.setClarityPreset((misc.clarityPreset + 1) % 4) },
            )
        }
        item {
            TvSettingRow(
                title = "Clarity spatial bypass",
                checked = misc.clarityAtmosBypass,
                onClick = { viewModel.setClarityAtmosBypass(!misc.clarityAtmosBypass) },
            )
        }
        item {
            TvSettingRow(
                title = "System audio effects",
                checked = misc.systemEffectsMode,
                onClick = { viewModel.setSystemEffectsMode(!misc.systemEffectsMode) },
            )
        }
        item { TvHeading("Loudness normalization") }
        item {
            TvChipBar(
                options = LoudnessMode.entries,
                selected = loudness.mode,
                onSelect = viewModel::setLoudnessMode,
                label = { it.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase) },
            )
        }
        item {
            TvNumberControl("Loudness preamp", loudness.preampDb.toDouble(), -12.0, 12.0, 0.5, "dB") {
                viewModel.setLoudnessPreamp(it.toFloat())
            }
        }
        item {
            TvSettingRow(
                title = "Automix and crossfade",
                subtitle = "Configure beat-matched DJ transitions and crossfade",
                value = "Open",
                onClick = { onNavigate("tv_automix") },
            )
        }
        ui.toastMessage?.let { item { TvMessage(it) } }
    }
}

@Composable
private fun TvGraphicEqualizer(viewModel: SettingsViewModel) {
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var presetDialog by remember { mutableStateOf<TvEqPresetAction?>(null) }
    var oldName by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var restoreFocus by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val toggle = remember { FocusRequester() }
    LaunchedEffect(restoreFocus) {
        if (restoreFocus) {
            list.scrollToItem(1)
            withFrameNanos { }
            runCatching { toggle.requestFocus() }
            restoreFocus = false
        }
    }
    val problem = eqPresetNameProblem(name, eq, renaming = oldName.takeIf { presetDialog == TvEqPresetAction.RENAME })
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        state = list,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item { TvHeading("15-band equalizer") }
        item {
            TvSettingRow(
                title = "Equalizer",
                subtitle = "Active preset: ${eq.presetName}",
                checked = eq.enabled,
                onClick = { viewModel.setEqualizerEnabled(!eq.enabled) },
                modifier = Modifier.focusRequester(toggle),
            )
        }
        item {
            TvChipBar(
                options = EqualizerPresets.ALL,
                selected = EqualizerPresets.ALL.firstOrNull { it.name == eq.presetName },
                onSelect = { it?.let { p -> viewModel.applyEqPreset(p.name) } },
                label = { it?.name.orEmpty() },
            )
        }
        if (eq.userPresets.isNotEmpty()) {
            item { TvHeading("Saved presets") }
            items(eq.userPresets, key = { "own:${it.name}" }) { preset ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvSettingRow(
                        title = preset.name,
                        value = if (eq.presetName == preset.name) "Active" else "Apply",
                        onClick = { viewModel.applyEqPreset(preset.name) },
                        modifier = Modifier.weight(1f),
                    )
                    TvIconCircleButton(Icons.Rounded.Edit, "Rename ${preset.name}", {
                        name = preset.name; oldName = preset.name; presetDialog = TvEqPresetAction.RENAME
                    }, size = 40.dp)
                    TvIconCircleButton(Icons.Rounded.Delete, "Delete ${preset.name}", {
                        oldName = preset.name; presetDialog = TvEqPresetAction.DELETE
                    }, size = 40.dp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (eq.userPresets.size < MAX_USER_EQ_PRESETS) {
                    TvPillButton("Save current curve", { name = ""; presetDialog = TvEqPresetAction.SAVE }, style = TvPillStyle.Primary)
                }
                TvPillButton("Reset to flat", { viewModel.applyEqPreset(EqualizerPresets.FLAT.name) }, style = TvPillStyle.Ghost)
            }
        }
        item { TvHeading("Frequency bands") }
        EQ_BAND_FREQS_HZ.forEachIndexed { index, frequency ->
            item(key = "band:$index") {
                TvNumberControl(
                    label = "${eqBandLabel(frequency)} Hz",
                    value = eq.gainsDb.getOrElse(index) { 0f }.toDouble(),
                    min = -EQ_MAX_GAIN_DB.toDouble(),
                    max = EQ_MAX_GAIN_DB.toDouble(),
                    step = 0.5,
                    unit = "dB",
                ) { viewModel.setEqBandGain(index, it.toFloat()) }
            }
        }
    }
    presetDialog?.let { action ->
        TvPlayerDialog(if (action == TvEqPresetAction.DELETE) "Delete equalizer preset?" else "Save equalizer preset", { presetDialog = null }) {
            if (action == TvEqPresetAction.DELETE) {
                item {
                    TvPillButton("Delete $oldName", {
                        viewModel.deleteEqPreset(oldName)
                        presetDialog = null
                        restoreFocus = true
                    }, style = TvPillStyle.Wine)
                }
            } else {
                item {
                    TvTextField(name, { name = it }, label = "Preset name", isError = problem != null && name.isNotEmpty())
                }
                problem?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = TvColors.WineText) } }
                if (problem == null) {
                    item {
                        TvPillButton("Save preset", {
                            if (action == TvEqPresetAction.SAVE) viewModel.saveEqPreset(name) else viewModel.renameEqPreset(oldName, name)
                            presetDialog = null
                            restoreFocus = true
                        }, style = TvPillStyle.Primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvAutoEqPanel(viewModel: AutoEqViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active by viewModel.enabled.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val index by viewModel.indexState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val auto by viewModel.autoPerDevice.collectAsStateWithLifecycle()
    val device by viewModel.currentDevice.collectAsStateWithLifecycle()
    val profiles by viewModel.deviceProfiles.collectAsStateWithLifecycle()
    val labels by viewModel.deviceLabels.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.loadIndex(); viewModel.messages.collect { message = context.getString(it) } }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item { TvHeading("AutoEQ headphone correction") }
        item {
            TvSettingRow(
                title = "AutoEQ correction",
                subtitle = state.entry?.name ?: "No headphone profile selected",
                checked = active,
                onClick = { viewModel.setEnabled(!active) },
            )
        }
        item {
            TvSettingRow(
                title = "Per-device profiles",
                subtitle = "Remember separate profiles for each speaker or headset",
                checked = auto,
                onClick = { viewModel.setAutoPerDevice(!auto) },
            )
        }
        device?.let { current ->
            item {
                TvSettingRow(
                    title = "Save profile for ${current.label}",
                    value = "Save",
                    onClick = { viewModel.saveForCurrentDevice() },
                )
            }
        }
        items(profiles.keys.toList(), key = { it }) { key ->
            TvSettingRow(
                title = labels[key] ?: key,
                subtitle = "Saved device profile",
                value = "Forget",
                onClick = { viewModel.forgetDevice(key) },
            )
        }
        item { TvTextField(query, viewModel::setQuery, label = "Find headphones or speakers…", searchIcon = true) }
        if (index == AutoEqViewModel.IndexState.ERROR) {
            item { TvMessage("AutoEQ catalogue could not load.") { viewModel.loadIndex(true) } }
        }
        if (index == AutoEqViewModel.IndexState.LOADING || busy) {
            item { TvMessage("Loading correction…") }
        }
        message?.let { item { TvMessage(it) } }
        items(results, key = { it.encodedPath }) { entry ->
            TvSettingRow(
                title = entry.name,
                subtitle = entry.subtitle,
                value = "Apply",
                onClick = { if (!busy) viewModel.select(entry) { message = "Profile loaded" } },
            )
        }
        item { TvHeading("Target curve & tone") }
        item {
            val targetOptions = listOf(AutoEqTargets.DEFAULT_TARGET_ID to "Original") + viewModel.targets.map { it.id to it.name }
            TvChipBar(
                options = targetOptions,
                selected = targetOptions.firstOrNull { it.first == state.targetId },
                onSelect = { it?.let { pair -> viewModel.setTarget(pair.first) } },
                label = { it?.second.orEmpty() },
            )
        }
        item { TvNumberControl("Bass", state.bassDb, -12.0, 12.0, 0.5, "dB") { viewModel.setBass(it) } }
        item { TvNumberControl("Tilt", state.tiltDbPerOctave, -1.5, 1.5, 0.1, "dB/oct") { viewModel.setTilt(it) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Reset to profile", { viewModel.resetToProfile() }, style = TvPillStyle.Ghost)
                TvPillButton("Clear correction", { viewModel.clearProfile() }, style = TvPillStyle.Ghost)
            }
        }
    }
}

@Composable
private fun TvParametricEqPanel(viewModel: AutoEqViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active by viewModel.enabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var imported by remember { mutableStateOf("") }
    var importOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var filtersBeforeDelete by remember { mutableStateOf<Int?>(null) }
    val addFilter = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(filtersBeforeDelete, state.settings.filters.size) {
        if (filtersBeforeDelete?.let { state.settings.filters.size < it } == true) {
            list.scrollToItem(5 + state.settings.filters.size)
            withFrameNanos { }
            runCatching { addFilter.requestFocus() }
            filtersBeforeDelete = null
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        state = list,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        item { TvHeading("Parametric EQ") }
        item {
            TvSettingRow(
                title = "Parametric EQ",
                checked = active,
                onClick = { viewModel.setEnabled(!active) },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPillButton("Start manual EQ", { viewModel.startManual() }, style = TvPillStyle.Primary)
                TvPillButton("Safe preamp", { viewModel.autoPreamp() }, style = TvPillStyle.Ghost)
            }
        }
        item { TvNumberControl("Preamp", state.settings.preampDb, -30.0, 20.0, 0.5, "dB") { viewModel.setPreamp(it) } }
        state.settings.filters.forEachIndexed { index, filter ->
            item(key = "filter:$index") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TvColors.Obsidian.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, TvColors.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Filter ${index + 1} · ${filter.type.code}", style = MaterialTheme.typography.titleMedium, color = TvColors.Cream)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TvFilterChip(if (filter.enabled) "Active" else "Bypassed", selected = filter.enabled, onClick = {
                                    viewModel.updateFilter(index, filter.copy(enabled = !filter.enabled))
                                })
                                TvFilterChip(filter.type.name, selected = false, onClick = {
                                    val types = PeqFilterType.entries
                                    viewModel.updateFilter(index, filter.copy(type = types[(types.indexOf(filter.type) + 1) % types.size]))
                                })
                                TvIconCircleButton(Icons.Rounded.Delete, "Remove filter ${index + 1}", {
                                    filtersBeforeDelete = state.settings.filters.size
                                    viewModel.removeFilter(index)
                                }, size = 36.dp)
                            }
                        }
                        TvNumberControl("Frequency", filter.frequencyHz, 10.0, 22_000.0, (filter.frequencyHz * 0.05).coerceAtLeast(1.0), "Hz") {
                            viewModel.updateFilter(index, filter.copy(frequencyHz = it))
                        }
                        if (filter.type.hasGain) {
                            TvNumberControl("Gain", filter.gainDb, -30.0, 30.0, 0.5, "dB") {
                                viewModel.updateFilter(index, filter.copy(gainDb = it))
                            }
                        }
                        TvNumberControl("Q factor", filter.q, 0.05, 20.0, 0.05, "") {
                            viewModel.updateFilter(index, filter.copy(q = it))
                        }
                    }
                }
            }
        }
        item(key = "peq_actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.settings.filters.size < PeqSettings.MAX_FILTERS) {
                    TvPillButton("Add filter", { viewModel.addFilter() }, Modifier.focusRequester(addFilter), style = TvPillStyle.Primary)
                }
                TvPillButton("Import APO", { importOpen = true }, style = TvPillStyle.Ghost)
                TvPillButton("Share APO", {
                    try { FileExportHelper(context.applicationContext).shareText(viewModel.exportSettings(), "Sonovo parametric EQ") }
                    catch (_: Exception) { message = "No compatible sharing app is installed on this TV." }
                }, style = TvPillStyle.Ghost)
            }
        }
        message?.let { item { TvMessage(it) } }
    }
    if (importOpen) TvPlayerDialog("Import parametric EQ", { importOpen = false }) {
        item { TvTextField(imported, { imported = it }, label = "Equalizer APO text", singleLine = false) }
        item {
            TvPillButton("Import", {
                if (viewModel.importSettings(imported)) importOpen = false else message = "No valid filters were found in that text."
            }, style = TvPillStyle.Primary)
        }
    }
}

@Composable
private fun TvNumberControl(
    label: String,
    value: Double,
    min: Double,
    max: Double,
    step: Double,
    unit: String,
    onChange: (Double) -> Unit,
) {
    val formatted = if (unit.isBlank()) "%.2f".format(value) else "%.2f %s".format(value, unit)
    TvStepperRow(
        label = label,
        valueText = formatted,
        canDecrease = value > min,
        canIncrease = value < max,
        onDecrease = { onChange((value - step).coerceIn(min, max)) },
        onIncrease = { onChange((value + step).coerceIn(min, max)) },
    )
}
