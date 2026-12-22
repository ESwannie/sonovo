package com.lastwave.app.tv

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.StreamingQuality
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.isLocalTrack
import com.lastwave.app.ui.common.ArtworkViewModel
import com.lastwave.app.ui.common.DownloadMenuViewModel
import com.lastwave.app.ui.common.GenreRowViewModel
import com.lastwave.app.ui.common.LocalArtworkViewModel
import com.lastwave.app.ui.common.RecommendationExclusionMenuViewModel
import com.lastwave.app.ui.common.StartMixMenuViewModel
import com.lastwave.app.ui.common.TrackDownloadStatus
import com.lastwave.app.ui.common.TrackLinkViewModel
import com.lastwave.app.ui.common.extractYouTubeVideoId
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.util.FileExportHelper
import kotlinx.coroutines.CancellationException

@Composable
fun TvTrackActions(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val extras: TvPlayerViewModel = hiltViewModel()
    val mixes: StartMixMenuViewModel = hiltViewModel()
    val links: TrackLinkViewModel = hiltViewModel()
    val genres: GenreRowViewModel = hiltViewModel()
    val exclusions: RecommendationExclusionMenuViewModel = hiltViewModel()
    val downloadMenu: DownloadMenuViewModel = hiltViewModel()
    val artwork: ArtworkViewModel = LocalArtworkViewModel.current ?: hiltViewModel()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keys by extras.likedKeys.collectAsStateWithLifecycle()
    val downloads by extras.downloadProgress.collectAsStateWithLifecycle()
    val download = downloads.values.firstOrNull { it.title == track.title && it.artist == track.artist }
    var addToPlaylist by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var customMinutes by remember { mutableStateOf("") }
    var genre by remember(track) { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var downloadStatus by remember(track) { mutableStateOf(TrackDownloadStatus.NOT_DOWNLOADED) }
    val song = track.mediaType == MediaType.SONG
    LaunchedEffect(track, song) {
        if (song) {
            genre = try { genres.resolve(track.title, track.artist).takeUnless { it.isBlank() || it.equals("unknown", true) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        }
    }
    LaunchedEffect(track, downloads) {
        downloadStatus = try { downloadMenu.checkStatus(track.title, track.artist) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { TrackDownloadStatus.NOT_DOWNLOADED }
    }
    fun download(quality: Int?) {
        downloadMenu.download(track.title, track.artist, track.album, track.artworkUrl, videoId = track.videoId, durationMs = track.durationMs, qualityOverride = quality)
        onDismiss()
    }
    val downloading = download != null && !download.isFinished && download.error == null
    TvSlideOverDrawer(track.title, onDismiss, subtitle = track.artist) {
        item { TvSettingRow("Play next", { viewModel.player.playNext(track); onDismiss() }, icon = Icons.Rounded.SkipNext) }
        item { TvSettingRow("Add to queue", { viewModel.player.addToQueue(track); onDismiss() }, icon = Icons.Rounded.QueueMusic) }
        item { TvSettingRow("Add to playlist", { addToPlaylist = true }, icon = Icons.Rounded.Add) }
        item {
            val liked = extras.isLiked(track, keys)
            TvSettingRow(
                title = if (liked) "Unlike" else "Like",
                onClick = { viewModel.toggleLiked(track); onDismiss() },
                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            )
        }
        if (song) item { TvSettingRow("Start radio", { mixes.startMix(track.title, track.artist, track.videoId); onDismiss() }, icon = Icons.Rounded.Radio) }
        if (!track.isLocalTrack()) item {
            when {
                downloading -> TvSettingRow("Cancel download", { extras.cancelDownload(track); onDismiss() }, value = "${download?.progressPercent}%", icon = Icons.Rounded.Close)
                downloadStatus == TrackDownloadStatus.DOWNLOADED -> TvMessage("Downloaded to this TV")
                else -> TvSettingRow("Download", { quality = true }, icon = Icons.Rounded.Download)
            }
        }
        item { TvSettingRow("More", { more = true }, value = "Artist, album, share", icon = Icons.Rounded.MoreHoriz) }
    }
    if (more) TvSlideOverDrawer(track.title, { more = false }, subtitle = track.artist) {
        status?.let { item { TvMessage(it) } }
        if (track.artist.isNotBlank()) item { TvSettingRow("Go to artist", { viewModel.openArtist(track.artist); onDismiss() }) }
        if (song) item { TvSettingRow("Go to album", { viewModel.openAlbum(track.album?.takeIf(String::isNotBlank) ?: track.title, track.artist); onDismiss() }) }
        genre?.let { value -> item { TvSettingRow("Explore ${value.lowercase()}", { viewModel.genreExplorer.explore(value); onDismiss() }) } }
        item { TvSettingRow("Song details", { details = true }) }
        item { TvSettingRow("Share song", {
            try {
                val id = track.videoId?.takeIf(String::isNotBlank) ?: extractYouTubeVideoId(track.playbackUrl)
                val text = "${track.title} — ${track.artist}" + (id?.let { "\nhttps://music.youtube.com/watch?v=$it" } ?: "")
                FileExportHelper(context.applicationContext).shareText(text, track.title)
            } catch (_: Exception) { status = "No compatible sharing app is installed on this TV." }
        }) }
        item { TvSettingRow("Copy song name", {
            clipboard.setText(AnnotatedString("${track.title} — ${track.artist}"))
            status = "Song copied"
        }) }
        item { TvSettingRow("Copy link", { links.copyYouTubeLink(track.title, track.artist, track.videoId, track.playbackUrl) }) }
        item { TvSettingRow("Refresh artwork", { artwork.refresh(track.title, track.artist); status = "Refreshing cover art…" }) }
        item { TvSettingRow("Sleep timer", { timer = true }) }
        if (song && !track.isLocalTrack()) item {
            TvSettingRow("Hide from recommendations", { exclusions.exclude(track); onDismiss() })
        }
    }
    if (quality) TvSlideOverDrawer("Download quality", { quality = false }) {
        item { TvButton("Use download settings", { download(null) }, Modifier.fillMaxWidth()) }
        listOf(
            StreamingQuality.DOLBY_ATMOS to "Dolby Atmos",
            StreamingQuality.MAX_HI_RES to "Hi-Res · 24-bit / 192 kHz",
            StreamingQuality.HI_RES_96 to "Hi-Res · 24-bit / 96 kHz",
            StreamingQuality.CD_LOSSLESS to "CD lossless",
            StreamingQuality.MP3_320 to "Standard · 320 kbps",
            StreamingQuality.DATA_SAVER to "Data saver",
            StreamingQuality.YOUTUBE to "YouTube Music",
        ).forEach { (tier, label) ->
            item { TvButton(label, { download(tier) }, Modifier.fillMaxWidth()) }
        }
    }
    if (addToPlaylist) TvAddToPlaylistDialog(track, { addToPlaylist = false }, viewModel)
    if (details) TvPlayerTrackDetailsDialog(track, { details = false })
    if (timer) TvSlideOverDrawer("Sleep timer", { timer = false }) {
        listOf(0, 15, 30, 60).forEach { minutes -> item {
            TvButton(if (minutes == 0) "Cancel timer" else "$minutes minutes", { viewModel.player.setSleepTimerMinutes(minutes); timer = false }, Modifier.fillMaxWidth())
        } }
        item { TvTextField(customMinutes, { customMinutes = it }, label = "Custom minutes") }
        val minutes = customMinutes.toIntOrNull()?.takeIf { it > 0 }
        if (minutes != null) item { TvButton("Set $minutes minute timer", { viewModel.player.setSleepTimerMinutes(minutes); timer = false }, Modifier.fillMaxWidth()) }
    }
}

@Composable
fun TvAddToPlaylistDialog(
    track: PlayableTrack,
    onDismiss: () -> Unit,
    viewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel(),
) {
    val playlists by viewModel.customPlaylists.collectAsStateWithLifecycle()
    val offline by viewModel.offlinePlaylists.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf("") }
    LaunchedEffect(viewModel) { viewModel.prepareCustomPlaylists() }
    TvSlideOverDrawer("Add to playlist", onDismiss) {
        if (track.isLocalTrack()) {
            items(offline, key = { it.id }) { playlist ->
                TvButton(playlist.name, {
                    viewModel.addToOfflinePlaylists(setOf(playlist.id), track)
                    onDismiss()
                }, Modifier.fillMaxWidth())
            }
        } else {
            items(playlists, key = { it.id }) { playlist ->
                TvButton(playlist.title, {
                    // Native repository keeps its duplicate policy; selecting a playlist never silently permits duplicates.
                    viewModel.addToPlaylists(setOf(playlist.id), emptySet(), track)
                    onDismiss()
                }, Modifier.fillMaxWidth())
            }
        }
        if (playlists.isEmpty() && (!track.isLocalTrack() || offline.isEmpty())) {
            item { TvMessage("Name a playlist to save this song.") }
        }
        item {
            TvTextField(title, { title = it }, label = "New playlist name")
        }
        if (title.isNotBlank()) item {
            TvButton("Create playlist and add", {
                if (track.isLocalTrack()) viewModel.createOfflinePlaylistAndAdd(title, track)
                else viewModel.createPlaylistAndAdd(title, track)
                onDismiss()
            }, Modifier.fillMaxWidth())
        }
    }
}
