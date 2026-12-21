@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.tv

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.lastwave.app.R
import com.lastwave.app.data.tvpair.TvPairingPayload
import com.lastwave.app.data.tvpair.TvPairingServer
import com.lastwave.app.data.tvpair.TvPairingSession
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SpotifyLoginViewModel
import com.lastwave.app.ui.settings.YouTubeLoginViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun rememberQrBitmap(content: String?, sizePx: Int = 340): ImageBitmap? {
    val state by produceState<ImageBitmap?>(initialValue = null, content, sizePx) {
        if (content.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            runCatching {
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
                val w = matrix.width
                val h = matrix.height
                val pixels = IntArray(w * h)
                val dark = 0xFF09090B.toInt()
                val light = 0xFFFFFFFF.toInt()
                for (y in 0 until h) {
                    val rowOffset = y * w
                    for (x in 0 until w) {
                        pixels[rowOffset + x] = if (matrix.get(x, y)) dark else light
                    }
                }
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                    setPixels(pixels, 0, w, 0, 0, w, h)
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return state
}

private fun formatPairingCode(code: String): String =
    if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code

@Composable
private fun TvPhonePairCard(
    onPaired: (TvPairingPayload) -> Unit,
    verifying: Boolean,
    connectedName: String?,
    statusError: String?,
    onUseBrowser: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val server = remember { TvPairingServer() }
    val serverScope = rememberCoroutineScope()
    var session by remember { mutableStateOf<TvPairingSession?>(null) }
    var startFailed by remember { mutableStateOf(false) }
    var receivedAccount by remember { mutableStateOf<String?>(null) }
    val latestOnPaired by rememberUpdatedState(onPaired)

    LaunchedEffect(server) {
        val started = withContext(Dispatchers.IO) {
            runCatching {
                server.start(serverScope) { payload ->
                    // Session cookies stay in memory and are never logged.
                    receivedAccount = payload.accountName.takeIf { it.isNotBlank() }
                    withContext(Dispatchers.Main) { latestOnPaired(payload) }
                }
            }.getOrNull()
        }
        session = started
        startFailed = started == null
    }
    DisposableEffect(server) {
        onDispose { runCatching { server.stop() } }
    }

    val qrBitmap = rememberQrBitmap(session?.qrUri)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = TvColors.Surface1.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, TvColors.Hairline),
        shadowElevation = 18.dp,
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Instant Phone Sign-In",
                    style = MaterialTheme.typography.titleLarge,
                    color = TvColors.Cream,
                )
                Surface(
                    shape = CircleShape,
                    color = TvColors.WineSoft,
                    border = BorderStroke(1.dp, TvColors.WineBorder),
                ) {
                    Text(
                        text = "SAME WI-FI",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = TvColors.WineText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                Surface(
                    modifier = Modifier.size(148.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 8.dp,
                ) {
                    Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "Scan QR code with Sonovo on your phone",
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = TvColors.Obsidian.copy(alpha = 0.45f),
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Scan with Sonovo on your phone",
                        style = MaterialTheme.typography.titleMedium,
                        color = TvColors.Cream,
                    )
                    Text(
                        text = "Open Settings -> Connect TV on your phone and scan this QR code or enter the pairing code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TvColors.Soft,
                    )
                    val activeSession = session
                    if (activeSession != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TvColors.Obsidian.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, TvColors.Hairline),
                        ) {
                            Text(
                                text = formatPairingCode(activeSession.code),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 3.sp,
                                color = TvColors.Cream,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                        Text(
                            text = "Listening on ${activeSession.host}:${activeSession.port}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = TvColors.Muted,
                        )
                    } else if (startFailed) {
                        Text(
                            text = "Connect this TV to Wi-Fi or Ethernet to pair from your phone, or use the TV browser below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TvColors.WineText,
                        )
                    } else {
                        Text(
                            text = "Preparing local pairing session…",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = TvColors.Muted,
                        )
                    }
                }
            }

            val statusText = when {
                verifying -> receivedAccount?.let { "Signing in as $it…" } ?: "Signing in from phone…"
                connectedName != null -> "Connected as $connectedName"
                statusError != null -> statusError
                else -> null
            }
            if (statusText != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (statusError != null) TvColors.WineSoft else TvColors.Surface2,
                    border = BorderStroke(1.dp, if (statusError != null) TvColors.WineBorder else TvColors.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (statusError != null) TvColors.WineText else TvColors.Cream,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Stays on your local network",
                    fontSize = 12.sp,
                    color = TvColors.Muted,
                )
                if (onUseBrowser != null) {
                    TvPillButton("Use TV browser", onUseBrowser, style = TvPillStyle.Ghost)
                }
            }
        }
    }
}

@Composable
internal fun TvLoginScreen(onNavigate: (String) -> Unit, viewModel: AuthViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ytViewModel: YouTubeLoginViewModel = hiltViewModel(context.tvAuthOwner())
    val ytState by ytViewModel.uiState.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var navigatedAfterPair by remember { mutableStateOf(false) }
    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { primaryFocus.requestFocus() }
    }
    LaunchedEffect(ytState.connectedName) {
        if (!navigatedAfterPair && ytState.connectedName != null) {
            navigatedAfterPair = true
            onNavigate(Screen.MainShell.route)
        }
    }

    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }
                    if (content != null) viewModel.restoreBackupOnly(content) else error = "Could not read backup."
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    error = failure.localizedMessage ?: "Could not open backup."
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 56.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1.06f),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(TvColors.Wine),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_logo),
                        contentDescription = "Sonovo",
                        modifier = Modifier.size(28.dp),
                    )
                }
                Text(
                    text = "sonovo",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.8).sp,
                    color = TvColors.Cream,
                )
            }

            Text(
                text = "LIVING ROOM EDITION",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                letterSpacing = 2.sp,
                color = TvColors.WineText,
            )

            Text(
                text = "Your music,\non the big screen.",
                style = MaterialTheme.typography.displaySmall,
                color = TvColors.Cream,
            )

            Text(
                text = "Stream YouTube Music, synced lyrics, AutoEQ, and Automix from the couch. Pair with your phone in seconds or jump straight in.",
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Soft,
            )

            FlowRow(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvPillButton(
                    label = "Continue as Guest",
                    onClick = viewModel::continueAsGuest,
                    style = TvPillStyle.Primary,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.focusRequester(primaryFocus),
                )
                TvPillButton(
                    label = "Open Downloads",
                    onClick = { onNavigate(Screen.Downloads.route) },
                    style = TvPillStyle.Ghost,
                    icon = Icons.Rounded.DownloadDone,
                )
                TvPillButton(
                    label = "Restore Backup",
                    onClick = {
                        runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                            .onFailure { error = "A file picker is unavailable on this TV." }
                    },
                    style = TvPillStyle.Ghost,
                    icon = Icons.Rounded.Restore,
                )
            }

            error?.let { message -> TvMessage(message) }
        }

        TvPhonePairCard(
            onPaired = { payload -> ytViewModel.attemptConnect(payload.cookieHeader) },
            verifying = ytState.verifying,
            connectedName = ytState.connectedName,
            statusError = ytState.errorMessage,
            onUseBrowser = { onNavigate("tv_youtube_account") },
            modifier = Modifier.weight(0.94f),
        )
    }
}

@Composable
internal fun TvYouTubeAccountScreen(viewModel: YouTubeLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner())) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Session secrets deliberately never enter saveable state or diagnostic output.
    var cookies by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }
    var browserAttempt by remember { mutableStateOf(false) }
    LaunchedEffect(browserAttempt, state.verifying, state.connectedName, state.errorMessage) {
        if (browserAttempt && !state.verifying && state.connectedName != null && state.errorMessage == null) {
            browser = false
            browserAttempt = false
        }
    }
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            item { TvHeading("YouTube Music") }
            item {
                Text(
                    text = "Scan the QR code with Sonovo on your phone for instant sign-in, or use the TV browser / exported cookies below.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TvColors.Soft,
                )
            }
            if (!state.verifying) {
                item {
                    TvPillButton(
                        label = "Open browser sign-in",
                        onClick = { browserAttempt = false; viewModel.dismissError(); browser = true },
                        style = TvPillStyle.Primary,
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = cookies,
                    onValueChange = { cookies = it },
                    label = { Text("Session cookies (optional keyboard fallback)") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvColors.Cream,
                        unfocusedBorderColor = TvColors.Hairline,
                        focusedTextColor = TvColors.Cream,
                        unfocusedTextColor = TvColors.Cream,
                    ),
                )
            }
            if (!state.verifying && cookies.isNotBlank()) {
                item {
                    TvPillButton(
                        label = "Connect with cookies",
                        onClick = { viewModel.attemptCookieConnect(cookies); cookies = "" },
                        style = TvPillStyle.Wine,
                    )
                }
            }
            if (state.verifying) item { TvMessage("Connecting…") }
            state.connectedName?.let { name -> item { TvMessage("Connected as $name") } }
            state.errorMessage?.let { message -> item { TvMessage(message, viewModel::dismissError) } }
        }

        Column(
            modifier = Modifier.weight(0.95f).fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
        ) {
            TvPhonePairCard(
                onPaired = { payload -> viewModel.attemptConnect(payload.cookieHeader) },
                verifying = state.verifying,
                connectedName = state.connectedName,
                statusError = state.errorMessage,
            )
        }
    }
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.YOUTUBE,
        busy = state.verifying,
        status = state.errorMessage ?: state.connectedName?.let { "Connected as $it" },
        onCookie = { browserAttempt = true; viewModel.attemptConnect(it) },
        onDismiss = { browser = false },
    )
}

@Composable
internal fun TvSpotifyAccountScreen(viewModel: SpotifyLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner())) {
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()
    val operation: TvSpotifySignInState = composeViewModel(viewModelStoreOwner = LocalContext.current.tvAuthOwner())
    var cookie by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }
    val busy = operation.busy
    val message = when (operation.outcome) {
        SpotifyLoginViewModel.Outcome.CONNECTED -> "Connected"
        SpotifyLoginViewModel.Outcome.SESSION_REFUSED -> "Spotify refused this session. Sign in again or enter a fresh cookie."
        SpotifyLoginViewModel.Outcome.FAILED -> "Could not save session."
        null -> null
    }
    val connect: (String) -> Unit = { operation.connect(viewModel, it) }
    LaunchedEffect(operation.outcome) {
        if (operation.outcome != null && operation.outcome != SpotifyLoginViewModel.Outcome.FAILED) cookie = ""
        if (operation.outcome == SpotifyLoginViewModel.Outcome.CONNECTED) browser = false
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(16.dp),
    ) {
        item { TvHeading("Spotify") }
        item { TvMessage(if (connected) "Connected" else "Connect to import playlists and use Spotify Canvas.") }
        if (!busy) {
            item {
                TvPillButton(
                    label = "Open browser sign-in",
                    onClick = { operation.clearOutcome(); browser = true },
                    style = TvPillStyle.Primary,
                )
            }
        }
        item {
            OutlinedTextField(
                value = cookie,
                onValueChange = { cookie = it },
                label = { Text("sp_dc cookie") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!busy && cookie.isNotBlank()) {
            item { TvPillButton("Connect", { connect(cookie) }, style = TvPillStyle.Wine) }
        }
        if (connected && !busy) {
            item { TvPillButton("Disconnect", viewModel::clearConnection, style = TvPillStyle.Ghost) }
        }
        if (busy) item { TvMessage("Connecting…") }
        message?.let { item { TvMessage(it) } }
    }
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.SPOTIFY,
        busy = busy,
        status = message,
        onCookie = connect,
        onDismiss = { browser = false },
    )
}

internal class TvSpotifySignInState : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<SpotifyLoginViewModel.Outcome?>(null)
        private set

    fun clearOutcome() { outcome = null }

    fun connect(viewModel: SpotifyLoginViewModel, cookie: String) {
        if (busy) return
        busy = true
        outcome = null
        viewModel.saveSpdc(cookie.trim()) {
            busy = false
            outcome = it
        }
    }
}

// Authentication must finish even when the user navigates away from its TV screen.
private fun Context.tvAuthOwner(): TvActivity {
    var context = this
    while (context is ContextWrapper) {
        if (context is TvActivity) return context
        context = context.baseContext
    }
    error("TV sign-in requires TvActivity")
}
