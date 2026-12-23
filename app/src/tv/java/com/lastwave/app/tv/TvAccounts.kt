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
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.SoundCloudLoginViewModel
import com.lastwave.app.ui.settings.SpotifyLoginViewModel
import com.lastwave.app.ui.settings.YouTubeLoginViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/**
 * Signs the TV in from Sonovo on a phone. [provider] is the one account this page is about;
 * null (first launch) takes every account the phone sends.
 */
@Composable
internal fun TvPhonePairPanel(
    provider: TvLoginProvider?,
    busy: Boolean,
    status: String?,
    failed: Boolean,
    modifier: Modifier = Modifier,
    onPaired: (TvPairingPayload) -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    // Owned by the activity, so a sign-in still finishes after this page closes.
    val owner = LocalContext.current.tvAuthOwner()
    val youTube: YouTubeLoginViewModel = hiltViewModel(owner)
    val soundCloud: SoundCloudLoginViewModel = hiltViewModel(owner)
    val spotify: SpotifyLoginViewModel = hiltViewModel(owner)
    val spotifySignIn: TvSpotifySignInState = composeViewModel(viewModelStoreOwner = owner)
    val server = remember { TvPairingServer() }
    val serverScope = rememberCoroutineScope()
    var session by remember { mutableStateOf<TvPairingSession?>(null) }
    var startFailed by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(false) }
    val latestOnPaired by rememberUpdatedState(onPaired)

    // Session secrets stay in memory and are never logged.
    fun deliver(payload: TvPairingPayload) {
        fun wanted(account: TvLoginProvider, secret: String?) =
            secret?.takeIf { it.isNotBlank() && (provider == null || provider == account) }
        val youTubeCookies = wanted(TvLoginProvider.YOUTUBE, payload.cookieHeader)
        val soundCloudToken = wanted(TvLoginProvider.SOUNDCLOUD, payload.soundCloudToken)
        val spotifyCookie = wanted(TvLoginProvider.SPOTIFY, payload.spotifyCookie)
        missing = listOfNotNull(youTubeCookies, soundCloudToken, spotifyCookie).isEmpty()
        youTubeCookies?.let(youTube::attemptConnect)
        soundCloudToken?.let { soundCloud.connectWithRawInput(it) {} }
        spotifyCookie?.let { spotifySignIn.connect(spotify, it) }
        latestOnPaired(payload)
    }

    LaunchedEffect(server) {
        // A code only lives five minutes, and Wi-Fi may still be connecting when the TV has just started.
        while (true) {
            session = withContext(Dispatchers.IO) {
                runCatching { server.start(serverScope) { payload -> withContext(Dispatchers.Main) { deliver(payload) } } }.getOrNull()
            }
            startFailed = session == null
            if (startFailed) delay(3_000L) else server.awaitClosed()
        }
    }
    DisposableEffect(server) {
        onDispose { runCatching { server.stop() } }
    }

    val qrBitmap = rememberQrBitmap(session?.qrUri)
    val problem = if (missing) "Your phone didn't send ${provider?.title}. Update Sonovo on your phone, connect ${provider?.title} in its settings, then scan again." else status?.takeIf { failed }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Box(Modifier.size(196.dp).background(Color.White, TvShape).padding(12.dp), contentAlignment = Alignment.Center) {
            if (qrBitmap != null) Image(qrBitmap, "Code to scan with Sonovo on your phone", Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Scan with Sonovo on your phone", style = MaterialTheme.typography.titleLarge, color = TvColors.Cream)
            Text(
                text = when {
                    startFailed -> "Connect this TV to Wi-Fi to sign in from your phone."
                    provider == null -> "On your phone, open Sonovo, tap your picture at the top, then Sign in a Google TV."
                    else -> "On your phone, connect ${provider.title} in Sonovo. Then tap your picture at the top and choose Sign in a Google TV."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Soft,
            )
            session?.let {
                Text("Can't scan? Type IP ${it.host}, port ${it.port}, code ${it.code}.", style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted)
            }
            Text(
                text = if (busy) "Signing in…" else problem ?: status ?: "Your sign-in stays on this Wi-Fi network.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (!busy && problem != null) TvColors.WineText else TvColors.Muted,
            )
            content()
        }
    }
}

@Composable
internal fun TvLoginScreen(viewModel: AuthViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ytViewModel: YouTubeLoginViewModel = hiltViewModel(context.tvAuthOwner())
    val ytState by ytViewModel.uiState.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var browser by remember { mutableStateOf(false) }
    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { primaryFocus.requestFocus() }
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
            provider = null,
            busy = ytState.verifying,
            status = ytState.errorMessage,
            failed = true,
            // The launch gate only opens for YouTube or a guest, so other accounts come in as a guest.
            onPaired = { payload -> if (payload.cookieHeader.isBlank()) viewModel.continueAsGuest() },
        ) {
            TvSettingRow("Use without an account", viewModel::continueAsGuest, Modifier.focusRequester(primaryFocus), icon = Icons.Rounded.PlayArrow)
            TvSettingRow("Sign in with the TV browser", { ytViewModel.dismissError(); browser = true }, icon = Icons.Rounded.Language)
            TvSettingRow("Restore a backup", {
                runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    .onFailure { error = "A file picker is unavailable on this TV." }
            }, icon = Icons.Rounded.Restore)
        }
        error?.let { message -> TvMessage(message) }
    }
    // The launch gate opens Home by itself once the account is saved.
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.YOUTUBE,
        busy = ytState.verifying,
        status = ytState.errorMessage,
        onCookie = ytViewModel::attemptConnect,
        onDismiss = { browser = false },
    )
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
            provider = TvLoginProvider.YOUTUBE,
            busy = state.verifying,
            status = state.errorMessage ?: state.connectedName?.let { "Connected as $it" },
            failed = state.errorMessage != null,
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
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        TvScreenHeader("Spotify", subtitle = if (connected) "Connected" else "Bring in your Spotify playlists")
        TvPhonePairPanel(
            provider = TvLoginProvider.SPOTIFY,
            busy = busy,
            status = message,
            failed = operation.outcome != SpotifyLoginViewModel.Outcome.CONNECTED,
            modifier = Modifier.padding(horizontal = TvGutter),
        ) {
            if (!busy) {
                TvSettingRow("Use the TV browser instead", { operation.clearOutcome(); browser = true }, icon = Icons.Rounded.Language)
                TvSettingRow("Paste session cookie", { pasting = true }, icon = Icons.Rounded.ContentPaste)
                if (connected) {
                    TvSettingRow("Show playlists in Library", { settings.setSpotifyPlaylistsSyncEnabled(!misc.spotifyPlaylistsSyncEnabled) }, checked = misc.spotifyPlaylistsSyncEnabled)
                    TvSettingRow("Disconnect", viewModel::clearConnection)
                }
            }
        }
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
