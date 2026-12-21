@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.settings.HomeSectionsViewModel

@Composable
fun TvHomeSectionsScreen(viewModel: HomeSectionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TvScreenHeader(
            title = "Home Sections",
            subtitle = "Toggle visibility, pin favorites to the top, or reorder shelves",
            actions = if (state.isLoaded) ({
                TvPillButton("Show all", viewModel::showAll, style = TvPillStyle.Primary, icon = Icons.Rounded.Visibility)
                TvPillButton("Reset", viewModel::resetAll, style = TvPillStyle.Ghost, icon = Icons.Rounded.RestartAlt)
            }) else null,
        )
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
        ) {
            if (!state.isLoaded) item(key = "loading") { TvMessage("Loading home preferences…") }
            if (state.isLoaded) {
                itemsIndexed(state.sections, key = { _, item -> item.id }) { index, section ->
                    val title = section.titleRes?.let { stringResource(it) } ?: section.rawTitle ?: section.id
                    val visible = section.id !in state.hiddenSections
                    val pinned = section.id in state.pinnedSections
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvSettingRow(
                            title = title,
                            subtitle = if (pinned) "Pinned to top" else null,
                            checked = visible,
                            onClick = { viewModel.toggleVisibility(section.id, !visible) },
                            modifier = Modifier.weight(1f),
                        )
                        TvIconCircleButton(
                            icon = Icons.Rounded.PushPin,
                            contentDescription = if (pinned) "Unpin $title" else "Pin $title",
                            onClick = { viewModel.togglePin(section.id) },
                            active = pinned,
                            size = 42.dp,
                        )
                        if (index > 0) {
                            TvIconCircleButton(
                                icon = Icons.Rounded.ArrowUpward,
                                contentDescription = "Move $title up",
                                onClick = { viewModel.moveSection(index, index - 1) },
                                size = 42.dp,
                            )
                        }
                        if (index < state.sections.lastIndex) {
                            TvIconCircleButton(
                                icon = Icons.Rounded.ArrowDownward,
                                contentDescription = "Move $title down",
                                onClick = { viewModel.moveSection(index, index + 1) },
                                size = 42.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
