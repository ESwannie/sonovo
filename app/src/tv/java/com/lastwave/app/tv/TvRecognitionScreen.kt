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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = TvColors.Surface1.copy(alpha = 0.9f),
            border = BorderStroke(1.dp, TvColors.Hairline),
            shadowElevation = 18.dp,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = TvColors.WineHi, modifier = Modifier.size(30.dp))
                    Text(
                        text = "MUSIC RECOGNITION",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        letterSpacing = 1.6.sp,
                        color = TvColors.WineText,
                    )
                }
                Text("Identify Music", style = MaterialTheme.typography.headlineMedium, color = TvColors.Cream)
                if (busy) {
                    TvMessage(if (state == RecognitionState.Listening) "Listening for music…" else "Identifying song…")
                    TvPillButton("Cancel", { viewModel.dismiss(context) }, style = TvPillStyle.Ghost)
                } else {
                    Text(
                        text = if (hasMic) {
                            "Listen with your TV microphone or capture audio playing on this device."
                        } else {
                            "This TV has no direct microphone access. You can still identify audio playing internally on Android 10+."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = TvColors.Soft,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (hasMic) {
                            TvPillButton("Listen with Mic", { start(false) }, style = TvPillStyle.Primary, icon = Icons.Rounded.Mic)
                        }
                        if (Build.VERSION.SDK_INT >= 29) {
                            TvPillButton(
                                label = "Identify Device Audio",
                                onClick = { start(true) },
                                style = if (hasMic) TvPillStyle.Ghost else TvPillStyle.Primary,
                                icon = Icons.Rounded.Hearing,
                            )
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
                        TvPillButton("Play this song", { viewModel.playSong(current.song) }, style = TvPillStyle.Primary, icon = Icons.Rounded.PlayArrow)
                    }
                    is RecognitionState.Failed -> TvMessage("Recognition: ${current.error.name.lowercase().replace('_', ' ')}. Try again or use Search.")
                    else -> Unit
                }
                notice?.let { TvMessage(it) }
            }
        }
    }
}
