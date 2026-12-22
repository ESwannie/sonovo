package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.util.GuessetteBridge
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class TvGuessetteViewModel @Inject constructor(
    private val localStatsRepository: LocalStatsRepository,
) : ViewModel() {
    suspend fun topArtists(): List<String> = runCatching {
        val local = localStatsRepository.loadFast()
        GuessetteBridge.extractTopArtists(
            local.topArtists.map { it.name } + local.topTracks.map { it.artist },
        )
    }.getOrDefault(emptyList())
}

private class TvExploreTile(val title: String, val route: String, val icon: ImageVector)

// Ordered to match TvMoodAccentPalette, one colour each.
private val TvExploreTiles = listOf(
    TvExploreTile("Moods and genres", MoodsRoutes.GROUPS, Icons.Rounded.AutoAwesome),
    TvExploreTile("Discover", Screen.Discover.route, Icons.Rounded.Explore),
    TvExploreTile("New releases", Screen.NewReleases.route, Icons.Rounded.NewReleases),
    TvExploreTile("Podcasts", Screen.Podcasts.route, Icons.Rounded.Podcasts),
    TvExploreTile("Your genres", Screen.Genres.route, Icons.Rounded.Category),
    TvExploreTile("Make a mix", Screen.Create.route, Icons.Rounded.Tune),
)

@Composable
internal fun TvExploreScreen(
    onNavigate: (String) -> Unit,
    guessetteViewModel: TvGuessetteViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        TvScreenHeader("Explore")
        TvExploreTiles.chunked(3).forEachIndexed { row, tiles ->
            Row(Modifier.padding(horizontal = TvGutter), horizontalArrangement = Arrangement.spacedBy(17.dp)) {
                tiles.forEachIndexed { column, tile ->
                    TvMoodTile(
                        title = tile.title,
                        onClick = { onNavigate(tile.route) },
                        modifier = Modifier.weight(1f),
                        accent = TvMoodAccentPalette[row * 3 + column],
                        height = 126.dp,
                        icon = tile.icon,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TvSettingRow("Listen together", { onNavigate(Screen.Jam.createRoute()) }, Modifier.weight(1f), icon = Icons.Rounded.Radio)
            TvSettingRow("Identify a song", { onNavigate("tv_recognition") }, Modifier.weight(1f), icon = Icons.Rounded.Mic)
            TvSettingRow("Your stats", { onNavigate(Screen.ListeningStats.route) }, Modifier.weight(1f), icon = Icons.Rounded.BarChart)
            TvSettingRow("Guessette", {
                scope.launch { GuessetteBridge.openInBrowser(context, guessetteViewModel.topArtists()) }
            }, Modifier.weight(1f), icon = Icons.Rounded.SportsEsports)
        }
    }
}
