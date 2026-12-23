@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.autoeq.AutoEqViewModel
import com.lastwave.app.util.FileExportHelper

private enum class TvEqPresetAction { SAVE, RENAME, DELETE }

private enum class TvEqualiserTab(val label: String) { PRESETS("Presets"), BANDS("Bands"), AUTOEQ("AutoEQ"), PARAMETRIC("Parametric") }

@Composable
internal fun TvEqualiserScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf(TvEqualiserTab.PRESETS) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Equaliser")
        TvChipBar(TvEqualiserTab.entries, tab, { tab = it }, { it.label })
        when (tab) {
            TvEqualiserTab.PRESETS -> TvEqPresets(viewModel)
            TvEqualiserTab.BANDS -> TvGraphicEqualizer(viewModel)
            TvEqualiserTab.AUTOEQ -> TvAutoEqPanel()
            TvEqualiserTab.PARAMETRIC -> TvParametricEqPanel()
        }
    }
}

@Composable
private fun TvEqPresets(viewModel: SettingsViewModel) {
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = TvListPadding) {
        item { TvSettingRow("Equaliser", { viewModel.setEqualizerEnabled(!eq.enabled) }, checked = eq.enabled) }
        items((eq.userPresets + EqualizerPresets.ALL).distinctBy { it.name }, key = { it.name }) { preset ->
            TvSettingRow(preset.name, { viewModel.applyEqPreset(preset.name) }, value = if (eq.enabled && preset.name == eq.presetName) "In use" else null)
        }
    }
}

@Composable
private fun TvGraphicEqualizer(viewModel: SettingsViewModel) {
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var presetDialog by remember { mutableStateOf<TvEqPresetAction?>(null) }
    var oldName by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    val problem = eqPresetNameProblem(name, eq, renaming = oldName.takeIf { presetDialog == TvEqPresetAction.RENAME })
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = TvListPadding) {
        item { TvSettingRow("Equaliser", { viewModel.setEqualizerEnabled(!eq.enabled) }, checked = eq.enabled) }
        item { TvEqBands(eq.gainsDb, viewModel::setEqBandGain) }
        if (eq.userPresets.size < MAX_USER_EQ_PRESETS) item {
            TvSettingRow("Save these bands", { name = ""; presetDialog = TvEqPresetAction.SAVE }, icon = Icons.Rounded.Add)
        }
        if (eq.userPresets.any { it.name == eq.presetName }) {
            item { TvSettingRow("Rename ${eq.presetName}", { name = eq.presetName; oldName = eq.presetName; presetDialog = TvEqPresetAction.RENAME }, icon = Icons.Rounded.Edit) }
            item { TvSettingRow("Delete ${eq.presetName}", { oldName = eq.presetName; presetDialog = TvEqPresetAction.DELETE }, icon = Icons.Rounded.Delete) }
        }
    }
    when (val action = presetDialog) {
        null -> Unit
        TvEqPresetAction.DELETE -> TvConfirmDrawer("Delete $oldName?", "The bands go back to a built-in preset.", "Delete", {
            viewModel.deleteEqPreset(oldName)
            presetDialog = null
        }) { presetDialog = null }
        else -> TvSlideOverDrawer(if (action == TvEqPresetAction.SAVE) "Save preset" else "Rename preset", { presetDialog = null }) {
            item { TvTextField(name, { name = it }, label = "Preset name", isError = problem != null && name.isNotEmpty()) }
            if (problem != null && name.isNotEmpty()) item { TvMessage(problem) }
            if (problem == null) item {
                TvSettingRow("Save", {
                    if (action == TvEqPresetAction.SAVE) viewModel.saveEqPreset(name) else viewModel.renameEqPreset(oldName, name)
                    presetDialog = null
                })
            }
        }
    }
}

/** Left and right pick a band. OK takes hold of it so up and down change it, and OK or Back lets go. */
@Composable
private fun TvEqBands(gains: List<Float>, onChange: (Int, Float) -> Unit) {
    var held by remember { mutableStateOf<Int?>(null) }
    BackHandler(held != null) { held = null }
    Column(Modifier.padding(horizontal = TvGutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (held == null) "Press OK on a band to change it" else "Up and down to change, OK when done",
            style = MaterialTheme.typography.bodyMedium,
            color = TvColors.Muted,
        )
        Row(Modifier.fillMaxWidth().height(216.dp).focusRestorer(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EQ_BAND_FREQS_HZ.forEachIndexed { index, frequency ->
                val gain = gains.getOrElse(index) { 0f }
                val label = eqBandLabel(frequency)
                TvFocusableSurface(
                    identity = "band:$index",
                    onClick = { held = if (held == index) null else index },
                    focusedContainerColor = if (held == index) TvColors.Wine else TvColors.Cream,
                    focusedContentColor = if (held == index) TvColors.Cream else TvColors.Obsidian,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics { contentDescription = "$label hertz, %+.1f decibels".format(gain) }
                        .onFocusChanged { if (!it.hasFocus && held == index) held = null }
                        .onPreviewKeyEvent { event ->
                            val step = when (event.key) {
                                Key.DirectionUp -> 0.5f
                                Key.DirectionDown -> -0.5f
                                else -> 0f
                            }
                            if (held != index || step == 0f) return@onPreviewKeyEvent false
                            if (event.type == KeyEventType.KeyDown) onChange(index, (gain + step).coerceIn(-EQ_MAX_GAIN_DB, EQ_MAX_GAIN_DB))
                            true
                        },
                ) {
                    Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("%+.1f".format(gain), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Box(Modifier.weight(1f).padding(vertical = 6.dp), contentAlignment = BiasAlignment(0f, -gain / EQ_MAX_GAIN_DB)) {
                            Box(Modifier.width(3.dp).fillMaxHeight().background(TvColors.Muted))
                            Box(Modifier.size(14.dp).background(LocalContentColor.current, CircleShape))
                        }
                        Text(label, fontSize = 12.sp, maxLines = 1)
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
    var targetsOpen by remember { mutableStateOf(false) }
    val targets = listOf(AutoEqTargets.DEFAULT_TARGET_ID to "Original") + viewModel.targets.map { it.id to it.name }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvTextField(query, viewModel::setQuery, label = "Find your headphones or speaker", searchIcon = true)
            LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
                if (index == AutoEqViewModel.IndexState.ERROR) item { TvMessage("The headphone list didn't load.") { viewModel.loadIndex(true) } }
                if (index == AutoEqViewModel.IndexState.LOADING || busy) item { TvMessage("Loading…") }
                message?.let { item { TvMessage(it) } }
                items(results, key = { it.encodedPath }) { entry ->
                    TvSettingRow(
                        title = entry.name,
                        subtitle = entry.subtitle,
                        value = if (entry.encodedPath == state.entry?.encodedPath) "In use" else null,
                        onClick = { if (!busy) viewModel.select(entry) { message = null } },
                    )
                }
            }
        }
        LazyColumn(Modifier.weight(1f).focusRestorer(), contentPadding = TvListPadding) {
            item { TvSettingRow("AutoEQ", { viewModel.setEnabled(!active) }, subtitle = state.entry?.name ?: "Nothing chosen yet", checked = active) }
            item { TvSettingRow("Target curve", { targetsOpen = true }, value = targets.firstOrNull { it.first == state.targetId }?.second) }
            item { TvNumberControl("Bass", state.bassDb, -12.0, 12.0, 0.5, "dB") { viewModel.setBass(it) } }
            item { TvNumberControl("Tilt", state.tiltDbPerOctave, -1.5, 1.5, 0.1, "dB") { viewModel.setTilt(it) } }
            item { TvSettingRow("Remember per device", { viewModel.setAutoPerDevice(!auto) }, checked = auto) }
            device?.let { current -> item { TvSettingRow("Save for ${current.label}", { viewModel.saveForCurrentDevice() }) } }
            items(profiles.keys.toList(), key = { it }) { key ->
                TvSettingRow(labels[key] ?: key, { viewModel.forgetDevice(key) }, subtitle = "Saved device", value = "Forget")
            }
            item { TvSettingRow("Reset bass and tilt", { viewModel.resetToProfile() }) }
            item { TvSettingRow("Clear correction", { viewModel.clearProfile() }) }
        }
    }
    if (targetsOpen) TvSlideOverDrawer("Target curve", { targetsOpen = false }) {
        items(targets, key = { it.first }) { (id, label) ->
            TvSettingRow(label, { viewModel.setTarget(id); targetsOpen = false }, value = if (id == state.targetId) "In use" else null)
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
            list.scrollToItem(3 + state.settings.filters.size)
            withFrameNanos { }
            runCatching { addFilter.requestFocus() }
            filtersBeforeDelete = null
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        state = list,
        contentPadding = TvListPadding,
    ) {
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
                TvPillButton("Safe preamp", { viewModel.autoPreamp() })
            }
        }
        item { TvNumberControl("Preamp", state.settings.preampDb, -30.0, 20.0, 0.5, "dB") { viewModel.setPreamp(it) } }
        state.settings.filters.forEachIndexed { index, filter ->
            item(key = "filter:$index") {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = TvGutter),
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
                            })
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
        item(key = "peq_actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.settings.filters.size < PeqSettings.MAX_FILTERS) {
                    TvPillButton("Add filter", { viewModel.addFilter() }, Modifier.focusRequester(addFilter), style = TvPillStyle.Primary)
                }
                TvPillButton("Import APO", { importOpen = true })
                TvPillButton("Share APO", {
                    try { FileExportHelper(context.applicationContext).shareText(viewModel.exportSettings(), "Sonovo parametric EQ") }
                    catch (_: Exception) { message = "No compatible sharing app is installed on this TV." }
                })
            }
        }
        message?.let { item { TvMessage(it) } }
    }
    if (importOpen) TvSlideOverDrawer("Import parametric EQ", { importOpen = false }) {
        item { TvTextField(imported, { imported = it }, label = "Equalizer APO text", singleLine = false) }
        message?.let { item { TvMessage(it) } }
        item {
            TvSettingRow("Import", {
                if (viewModel.importSettings(imported)) importOpen = false else message = "No valid filters were found in that text."
            })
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
    val formatted = if (unit.isBlank()) "%.2f".format(value) else "%.1f %s".format(value, unit)
    TvStepperRow(
        label = label,
        valueText = formatted,
        canDecrease = value > min,
        canIncrease = value < max,
        onDecrease = { onChange((value - step).coerceIn(min, max)) },
        onIncrease = { onChange((value + step).coerceIn(min, max)) },
    )
}
