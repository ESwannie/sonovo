@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.tv

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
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
import com.lastwave.app.data.tvpair.TvPairingPayload
import com.lastwave.app.data.tvpair.TvPairingServer
import com.lastwave.app.data.tvpair.TvPairingSession
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel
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
private fun TvPhonePairPanel(
    onPaired: (TvPairingPayload) -> Unit,
    verifying: Boolean,
    connectedName: String?,
    statusError: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit = {},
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
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Box(Modifier.size(196.dp).background(Color.White, TvShape).padding(12.dp), contentAlignment = Alignment.Center) {
            if (qrBitmap != null) Image(qrBitmap, "Code to scan with Sonovo on your phone", Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Scan with Sonovo on your phone", style = MaterialTheme.typography.titleLarge, color = TvColors.Cream)
            Text(
                text = when {
                    startFailed -> "Connect this TV to Wi-Fi to sign in from your phone."
                    session == null -> "Getting a code ready…"
                    else -> "On your phone, open Settings, then Connect TV. Scan the code or type ${session?.let { formatPairingCode(it.code) }}."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Soft,
            )
            Text(
                text = when {
                    verifying -> receivedAccount?.let { "Signing in as $it…" } ?: "Signing in…"
                    connectedName != null -> "Connected as $connectedName"
                    statusError != null -> statusError
                    else -> "Your sign-in stays on this Wi-Fi network."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (statusError != null) TvColors.WineText else TvColors.Muted,
            )
            content()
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

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = TvOverscanVertical + 10.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("sonovo", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, color = TvColors.Cream)
            Text("Your music, on the big screen.", style = MaterialTheme.typography.titleLarge, color = TvColors.Soft)
        }
        TvPhonePairPanel(
            onPaired = { payload -> ytViewModel.attemptConnect(payload.cookieHeader) },
            verifying = ytState.verifying,
            connectedName = ytState.connectedName,
            statusError = ytState.errorMessage,
        ) {
            TvSettingRow("Use without an account", viewModel::continueAsGuest, Modifier.focusRequester(primaryFocus), icon = Icons.Rounded.PlayArrow)
            TvSettingRow("Sign in with the TV browser", { onNavigate("tv_youtube_account") }, icon = Icons.Rounded.Language)
            TvSettingRow("Restore a backup", {
                runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    .onFailure { error = "A file picker is unavailable on this TV." }
            }, icon = Icons.Rounded.Restore)
        }
        error?.let { message -> TvMessage(message) }
    }
}

@Composable
internal fun TvYouTubeAccountScreen(viewModel: YouTubeLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner())) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Session secrets deliberately never enter saveable state or diagnostic output.
    var cookies by remember { mutableStateOf("") }
    var pasting by remember { mutableStateOf(false) }
    var browser by remember { mutableStateOf(false) }
    var browserAttempt by remember { mutableStateOf(false) }
    LaunchedEffect(browserAttempt, state.verifying, state.connectedName, state.errorMessage) {
        if (browserAttempt && !state.verifying && state.connectedName != null && state.errorMessage == null) {
            browser = false
            browserAttempt = false
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        TvScreenHeader("YouTube Music")
        TvPhonePairPanel(
            onPaired = { payload -> viewModel.attemptConnect(payload.cookieHeader) },
            verifying = state.verifying,
            connectedName = state.connectedName,
            statusError = state.errorMessage,
            modifier = Modifier.padding(horizontal = TvGutter),
        ) {
            if (!state.verifying) {
                TvSettingRow("Use the TV browser instead", { browserAttempt = false; viewModel.dismissError(); browser = true }, icon = Icons.Rounded.Language)
                TvSettingRow("Paste session cookies", { pasting = true }, icon = Icons.Rounded.ContentPaste)
            }
        }
    }
    if (pasting) TvSlideOverDrawer("Session cookies", { pasting = false; cookies = "" }) {
        item { TvTextField(cookies, { cookies = it }, label = "Cookies", visualTransformation = PasswordVisualTransformation(), singleLine = false) }
        if (cookies.isNotBlank()) item {
            TvSettingRow("Connect", { viewModel.attemptCookieConnect(cookies); cookies = ""; pasting = false })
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
internal fun TvSpotifyAccountScreen(
    viewModel: SpotifyLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner()),
    settings: SettingsViewModel = hiltViewModel(),
) {
    val misc by settings.misc.collectAsStateWithLifecycle()
    var pasting by remember { mutableStateOf(false) }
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
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvScreenHeader("Spotify", subtitle = if (connected) "Connected" else "Bring in your Spotify playlists")
        if (busy) TvMessage("Connecting…") else Column {
            TvSettingRow("Sign in with the TV browser", { operation.clearOutcome(); browser = true }, icon = Icons.Rounded.Language)
            TvSettingRow("Paste session cookie", { pasting = true }, icon = Icons.Rounded.ContentPaste)
            if (connected) {
                TvSettingRow("Show playlists in Library", { settings.setSpotifyPlaylistsSyncEnabled(!misc.spotifyPlaylistsSyncEnabled) }, checked = misc.spotifyPlaylistsSyncEnabled)
                TvSettingRow("Disconnect", viewModel::clearConnection)
            }
        }
        message?.let { TvMessage(it) }
    }
    if (pasting) TvSlideOverDrawer("Spotify session cookie", { pasting = false; cookie = "" }) {
        item { TvTextField(cookie, { cookie = it }, label = "sp_dc cookie", visualTransformation = PasswordVisualTransformation()) }
        if (cookie.isNotBlank()) item { TvSettingRow("Connect", { connect(cookie); pasting = false }) }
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
internal fun Context.tvAuthOwner(): TvActivity {
    var context = this
    while (context is ContextWrapper) {
        if (context is TvActivity) return context
        context = context.baseContext
    }
    error("TV sign-in requires TvActivity")
}
