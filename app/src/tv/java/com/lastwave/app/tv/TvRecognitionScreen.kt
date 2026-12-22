package com.lastwave.app.tv

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.recognition.MusicRecognitionViewModel
import com.lastwave.app.ui.recognition.RecognitionState

@Composable
internal fun TvRecognitionScreen(viewModel: MusicRecognitionViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasMic = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
    var internalAudio by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.startWithProjectionResult(context, result.resultCode, result.data!!)
        } else {
            notice = "Audio capture was not allowed. Playback is unaffected."
        }
    }
    val startCapture: () -> Unit = {
        if (internalAudio && Build.VERSION.SDK_INT >= 29) {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            runCatching { projection.launch(checkNotNull(manager).createScreenCaptureIntent()) }
                .onFailure { notice = "Internal audio capture is unavailable on this TV." }
        } else {
            viewModel.start(context = context)
        }
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCapture() else viewModel.onPermissionDenied()
    }
    val start: (Boolean) -> Unit = { internal ->
        internalAudio = internal
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startCapture()
        else runCatching { microphone.launch(Manifest.permission.RECORD_AUDIO) }.onFailure { viewModel.onPermissionDenied() }
    }
    DisposableEffect(viewModel) { onDispose { viewModel.dismiss(context) } }
    val busy = state == RecognitionState.Listening || state == RecognitionState.Identifying
    BackHandler(busy) { viewModel.dismiss(context) }

    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(120.dp).background(TvColors.Wine, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = TvColors.Cream, modifier = Modifier.size(56.dp))
        }
        Text(
            text = when (state) {
                RecognitionState.Listening -> "Listening…"
                RecognitionState.Identifying -> "Finding the song…"
                else -> "What is this song?"
            },
            style = MaterialTheme.typography.headlineMedium,
            color = TvColors.Cream,
        )
        if (busy) {
            TvPillButton("Cancel", { viewModel.dismiss(context) }, style = TvPillStyle.Primary)
        } else {
            Text(
                if (hasMic) "Listen through the microphone, or check audio already playing on this TV." else "Check audio already playing on this TV.",
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Soft,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasMic) TvPillButton("Listen", { start(false) }, style = TvPillStyle.Primary, icon = Icons.Rounded.Mic)
                if (Build.VERSION.SDK_INT >= 29) {
                    TvPillButton("Check TV audio", { start(true) }, style = if (hasMic) TvPillStyle.Ghost else TvPillStyle.Primary, icon = Icons.Rounded.Hearing)
                }
            }
        }
        when (val current = state) {
            is RecognitionState.Found -> {
                if (current.isResolving) TvMessage("Opening song…")
                if (current.error != null) TvMessage("This song could not be opened. Check your connection and try again.")
                TvTrackRowInternal(
                    title = current.song.title,
                    subtitle = current.song.artist,
                    artworkUrl = current.song.coverUrl,
                    onClick = { viewModel.playSong(current.song) },
                )
            }
            is RecognitionState.Failed -> Text("Couldn't find it (${current.error.tvLabel().lowercase()}). Try again or use Search.", style = MaterialTheme.typography.bodyLarge, color = TvColors.Soft)
            else -> Unit
        }
        notice?.let { TvMessage(it) }
    }
}
