@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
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

private const val ROUTE_GUESSETTE = "external_guessette"

private data class TvExploreDestination(
    val title: String,
    val subtitle: String,
    val route: String,
    val icon: ImageVector,
    val accent: Color,
)

@Composable
internal fun TvExploreScreen(
    onNavigate: (String) -> Unit,
    guessetteViewModel: TvGuessetteViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val destinations = listOf(
        TvExploreDestination("Moods & Genres", "Browse playlists by vibe or energy", MoodsRoutes.GROUPS, Icons.Rounded.AutoAwesome, TvMoodAccentPalette[0]),
        TvExploreDestination("Discover", "Personalized tracks & surprise radio", Screen.Discover.route, Icons.Rounded.Explore, TvMoodAccentPalette[1]),
        TvExploreDestination("Guessette by Sonovo", "Guess songs from your top artists", ROUTE_GUESSETTE, Icons.Rounded.SportsEsports, TvMoodAccentPalette[3]),
        TvExploreDestination("New Releases", "Fresh albums & singles out now", Screen.NewReleases.route, Icons.Rounded.NewReleases, TvMoodAccentPalette[2]),
        TvExploreDestination("Genre Explorer", "Dive into your top listening genres", Screen.Genres.route, Icons.Rounded.Category, TvMoodAccentPalette[3]),
        TvExploreDestination("Podcasts", "Shows, episodes, and resume playback", Screen.Podcasts.route, Icons.Rounded.Podcasts, TvMoodAccentPalette[4]),
        TvExploreDestination("Generate Mix", "Build smart playlists from seeds or tags", Screen.Create.route, Icons.Rounded.Tune, TvMoodAccentPalette[5]),
        TvExploreDestination("Listen Together", "Host or join a live synced Jam room", Screen.Jam.createRoute(), Icons.Rounded.Group, TvMoodAccentPalette[0]),
        TvExploreDestination("Identify Music", "Recognize songs playing nearby", "tv_recognition", Icons.Rounded.GraphicEq, TvMoodAccentPalette[2]),
        TvExploreDestination("Listening Stats", "Playtime, streaks, rankings & habits", Screen.ListeningStats.route, Icons.Rounded.BarChart, TvMoodAccentPalette[3]),
        TvExploreDestination("Listening History", "Recent plays, top albums & artists", "tv_history", Icons.Rounded.History, TvMoodAccentPalette[1]),
        TvExploreDestination("Import Playlists", "Bring playlists from Spotify, Apple & CSV", Screen.ExternalPlaylistImport.route, Icons.Rounded.PlaylistAdd, TvMoodAccentPalette[4]),
        TvExploreDestination("Home Sections", "Pin, reorder, or hide shelves on Home", Screen.HomeSections.route, Icons.Rounded.ViewAgenda, TvMoodAccentPalette[5]),
        TvExploreDestination("Storage & Cache", "Manage offline downloads & audio cache", Screen.Storage.route, Icons.Rounded.Storage, TvMoodAccentPalette[2]),
        TvExploreDestination("Excluded Songs", "Review songs hidden from recommendations", Screen.ExcludedSongs.route, Icons.Rounded.Block, TvMoodAccentPalette[0]),
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TvScreenHeader(
            title = "Explore Sonovo",
            subtitle = "Discovery, mixes, podcasts, stats, and living-room tools",
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f).fillMaxWidth().focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        ) {
            items(destinations, key = { it.route }) { item ->
                TvFeatureTile(
                    title = item.title,
                    subtitle = item.subtitle,
                    icon = item.icon,
                    accent = item.accent,
                    onClick = {
                        if (item.route == ROUTE_GUESSETTE) {
                            scope.launch {
                                GuessetteBridge.openInBrowser(context, guessetteViewModel.topArtists())
                            }
                        } else {
                            onNavigate(item.route)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
