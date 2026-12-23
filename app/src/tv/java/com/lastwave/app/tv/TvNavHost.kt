package com.lastwave.app.tv

import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.navigation.*

@Composable
internal fun TvNavHost(navController: NavHostController) {
    // Library tabs replace each other, so Back leaves Library instead of replaying every tab visited.
    val openFromLibrary: (String) -> Unit = { target ->
        navController.navigate(target) {
            if (TvLibraryTabs.any { it.first == target }) popUpTo(Screen.Playlist.route)
            launchSingleTop = true
        }
    }
    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route,
        // Snap exit to alpha 0 immediately so transparent TV screens never overlap during route swaps or full-bleed switches.
        enterTransition = { fadeIn(snap()) },
        exitTransition = { fadeOut(snap()) },
        popEnterTransition = { fadeIn(snap()) },
        popExitTransition = { fadeOut(snap()) },
    ) {

        composable(Screen.Playlist.route) { TvFocusScope { TvLibraryScreen(openFromLibrary) } }
        composable(Screen.Settings.route) { TvFocusScope { TvSettingsScreen({ navController.navigate(it) }) } }
        composable("tv_explore") { TvFocusScope { TvExploreScreen({ navController.navigate(it) }) } }
        composable("tv_player") { TvFocusScope { TvNowPlayingScreen({ navController.navigate(it) }) } }
        composable("tv_automix") { TvFocusScope { TvAutomixScreen({ navController.navigate(it) }) } }
        composable("tv_audio_settings") { TvFocusScope { TvEqualiserScreen() } }
        composable("tv_youtube_account") { TvFocusScope { TvYouTubeAccountScreen() } }
        composable("tv_spotify_account") { TvFocusScope { TvSpotifyAccountScreen() } }
        composable("tv_permissions") { TvFocusScope { TvPermissionsScreen() } }
        composable("tv_updates") { TvFocusScope { TvUpdateScreen() } }
        composable("tv_recognition") { TvFocusScope { TvRecognitionScreen() } }
        composable("tv_local_music") { TvFocusScope { TvLocalMusicScreen(openFromLibrary) } }

        composable(Screen.Splash.route) {
            val gateViewModel: LaunchGateViewModel = hiltViewModel()
            val gateTarget by gateViewModel.gateTarget.collectAsStateWithLifecycle()

            LaunchedEffect(gateTarget) {
                when (gateTarget) {
                    LaunchGateViewModel.GateTarget.MainShell -> navController.navigate(Screen.MainShell.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                    LaunchGateViewModel.GateTarget.Login -> navController.navigate(Screen.Login.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                    LaunchGateViewModel.GateTarget.Loading -> Unit // keep waiting
                }
            }

            LaunchGate()
        }

        composable(Screen.Login.route) {
            val authViewModel: AuthViewModel = hiltViewModel()
            val gateViewModel: LaunchGateViewModel = hiltViewModel()
            val gateTarget by gateViewModel.gateTarget.collectAsStateWithLifecycle()
            val webAuthState by authViewModel.webAuthState.collectAsStateWithLifecycle()

            LaunchedEffect(gateTarget, webAuthState) {
                if (gateTarget == LaunchGateViewModel.GateTarget.MainShell &&
                    webAuthState == com.lastwave.app.ui.auth.WebAuthState.Idle
                ) {
                    navController.navigate(Screen.MainShell.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                }
            }

            TvFocusScope { TvLoginScreen(authViewModel) }
        }

        composable(Screen.MainShell.route) { TvFocusScope { TvHomeScreen({ navController.navigate(it) }) } }

        composable(Screen.Create.route) { backStackEntry ->
            TvFocusScope {
                TvGenerateScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Genres.route) { backStackEntry ->
            TvFocusScope {
                TvGenresScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.ListeningStats.route) { backStackEntry ->
            TvFocusScope {
                TvStatsScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Wrapped.route) {
            // Slides are laid out for phones; a TV is only 540 dp tall.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * 0.8f, density.fontScale)) {
                TvFocusScope { com.lastwave.app.ui.wrapped.WrappedRoute(onClose = { navController.popBackStack() }, remote = true) }
            }
        }

        composable("tv_scrobbling") { TvFocusScope { TvScrobblingScreen() } }
        composable("tv_youtube_sync") { TvFocusScope { TvYouTubeSyncScreen() } }
        composable("tv_backup") { TvFocusScope { TvBackupScreen({ navController.navigate(it) }) } }

        composable(Screen.SpotifyLogin.route) { TvFocusScope { TvSpotifyAccountScreen() } }
        composable(Screen.SpotifyTokenImport.route) { TvFocusScope { TvSpotifyAccountScreen() } }
        composable(Screen.SoundCloud.route) { TvFocusScope { TvSoundCloudScreen(openFromLibrary) } }
        composable(Screen.SoundCloudLogin.route) { TvFocusScope { TvSoundCloudAccountScreen() } }

        composable(
            route = Screen.Jam.route,
            arguments = listOf(
                androidx.navigation.navArgument("code") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { backStackEntry ->
            val code = backStackEntry.arguments?.getString("code")
            TvFocusScope { TvJamScreen({ navController.navigate(it) }, code) }
        }

        composable(Screen.YouTubeImport.route) { backStackEntry ->
            TvFocusScope {
                TvYouTubeImportScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.YouTubeLogin.route) { TvFocusScope { TvYouTubeAccountScreen() } }

        composable(Screen.ExternalPlaylistImport.route) { backStackEntry ->
            TvFocusScope {
                TvExternalImportScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Downloads.route) { backStackEntry ->
            TvFocusScope {
                TvDownloadsScreen(openFromLibrary)
            }
        }

        composable(Screen.Storage.route) { backStackEntry ->
            TvFocusScope {
                TvStorageScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.HomeSections.route) { backStackEntry ->
            TvFocusScope {
                TvHomeSectionsScreen()
            }
        }

        composable(Screen.ExcludedSongs.route) { backStackEntry ->
            TvFocusScope {
                TvExcludedSongsScreen()
            }
        }

        composable(
            route = Screen.Search.route,
            arguments = listOf(
                androidx.navigation.navArgument("q") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            TvFocusScope {
                TvSearchScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Discover.route) { backStackEntry ->
            TvFocusScope {
                TvDiscoverScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.NewReleases.route) { backStackEntry ->
            TvFocusScope {
                TvNewReleasesScreen({ navController.navigate(it) })
            }
        }

        composable(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) { backStackEntry ->
            TvFocusScope {
                TvMoodsScreen({ navController.navigate(it) })
            }
        }

        composable(
            route = com.lastwave.app.ui.moods.MoodsRoutes.CATEGORY,
            arguments = listOf("browseId", "params", "title").map { name ->
                androidx.navigation.navArgument(name) {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                }
            },
        ) { backStackEntry ->
            TvFocusScope {
                TvMoodCategoryScreen({ navController.navigate(it) })
            }
        }

        composable(Screen.Podcasts.route) { backStackEntry ->
            TvFocusScope {
                TvPodcastsScreen({ navController.navigate(it) })
            }
        }

        composable(
            route = Screen.PodcastShow.route,
            arguments = listOf(
                androidx.navigation.navArgument("showId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val showId = backStackEntry.arguments?.getString("showId").orEmpty()
            TvFocusScope {
                TvPodcastShowScreen(showId, { navController.navigate(it) })
            }
        }

        composable(
            route = Screen.FeedPlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.StringType
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
            TvFocusScope {
                TvFeedPlaylistScreen(playlistId, { navController.navigate(it) })
            }
        }

        composable(
            route = Screen.PlaylistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("playlistId") {
                    type = androidx.navigation.NavType.LongType
                },
            ),
        ) { backStackEntry ->
            val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: return@composable
            TvFocusScope {
                TvPlaylistDetailScreen(playlistId, { navController.navigate(it) })
            }
        }

        composable(
            route = Screen.ArtistDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("artistName") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("browseId") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val artistName = backStackEntry.arguments?.getString("artistName").orEmpty()
            val browseId = backStackEntry.arguments?.getString("browseId")?.takeIf(String::isNotBlank)
            TvFocusScope {
                TvArtistDetailScreen(artistName, browseId, { navController.navigate(it) })
            }
        }

        composable(
            route = Screen.AlbumDetail.route,
            arguments = listOf(
                androidx.navigation.navArgument("albumTitle") { type = androidx.navigation.NavType.StringType },
                androidx.navigation.navArgument("artistName") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
                androidx.navigation.navArgument("browseId") {
                    type = androidx.navigation.NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val albumTitle = backStackEntry.arguments?.getString("albumTitle").orEmpty()
            val artistName = backStackEntry.arguments?.getString("artistName").orEmpty()
            val browseId = backStackEntry.arguments?.getString("browseId")?.takeIf(String::isNotBlank)
            TvFocusScope {
                TvAlbumDetailScreen(albumTitle, artistName, browseId, { navController.navigate(it) })
            }
        }
    }
}

@Composable
private fun LaunchGate() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("sonovo", fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2).sp, color = TvColors.WineHi)
    }
}
