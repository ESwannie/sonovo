package com.lastwave.app.ui.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.soundcloud.SoundCloudAuthManager
import com.lastwave.app.data.spotify.SpotifyPreferences
import com.lastwave.app.data.tvpair.TvPairingClient
import com.lastwave.app.data.tvpair.TvPairingPayload
import com.lastwave.app.data.tvpair.TvPairingProtocol
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ConnectTvState {
    data object Idle : ConnectTvState
    data object Sending : ConnectTvState
    data object Paired : ConnectTvState
    data class Error(val message: String) : ConnectTvState
}

@HiltViewModel
class ConnectTvViewModel @Inject constructor(
    private val authManager: YtMusicAuthManager,
    private val soundCloud: SoundCloudAuthManager,
    private val spotify: SpotifyPreferences,
    private val pairingClient: TvPairingClient,
) : ViewModel() {
    /** Names of the accounts a scan will sign the TV in to. */
    val accounts = combine(authManager.connection, soundCloud.connection, spotify.isConnected) { yt, sc, sp ->
        listOfNotNull("YouTube Music".takeIf { yt.isConnected }, "SoundCloud".takeIf { sc.isConnected }, "Spotify".takeIf { sp })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _state = MutableStateFlow<ConnectTvState>(ConnectTvState.Idle)
    val state = _state.asStateFlow()

    fun reset() {
        _state.value = ConnectTvState.Idle
    }

    fun pairFromQr(rawQr: String) {
        val target = TvPairingProtocol.parseQrUri(rawQr)
        if (target == null) {
            _state.value = ConnectTvState.Error("That QR code isn't a Sonovo TV pairing code on your Wi-Fi.")
            return
        }
        sendToTv(target.host, target.port, target.code, target.token)
    }

    fun pairManual(hostInput: String, portInput: String, codeInput: String) {
        val rawHost = hostInput.trim()
        val host = rawHost.substringBefore(':').trim()
        val port = portInput.trim().ifEmpty { rawHost.substringAfter(':', "").trim() }.toIntOrNull()
        if (host.isBlank() || port == null) {
            _state.value = ConnectTvState.Error("Enter the TV IP and port shown on screen (e.g. 192.168.1.20 and 45123).")
            return
        }
        sendToTv(host, port, codeInput, token = "")
    }

    private fun sendToTv(host: String, port: Int, code: String, token: String) {
        val account = authManager.connection.value
        _state.value = ConnectTvState.Sending
        viewModelScope.launch {
            val result = pairingClient.sendPairing(
                host = host,
                port = port,
                code = code,
                token = token,
                payload = TvPairingPayload(
                    cookieHeader = authManager.cookieHeaderValue(account).orEmpty(),
                    accountName = account.accountName,
                    channelHandle = account.channelHandle,
                    photoUrl = account.photoUrl,
                    soundCloudToken = soundCloud.connection.value.oauthToken.takeIf { it.isNotBlank() },
                    spotifyCookie = spotify.spdc.first(),
                ),
            )
            _state.value = result.fold(
                onSuccess = { ConnectTvState.Paired },
                onFailure = { ConnectTvState.Error(it.localizedMessage ?: "Couldn't reach your TV on Wi-Fi.") },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectTvSheet(
    onDismiss: () -> Unit,
    viewModel: ConnectTvViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val pairState by viewModel.state.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeUseLetters by remember { mutableStateOf(false) }
    val portFocus = remember { FocusRequester() }
    val codeFocus = remember { FocusRequester() }

    val qrScanner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val contents = result.data?.getStringExtra(QrScannerActivity.EXTRA_RESULT)
            if (!contents.isNullOrBlank()) {
                viewModel.pairFromQr(contents)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.reset()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Sign in a Google TV", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { viewModel.reset(); onDismiss() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (accounts.isEmpty()) {
                Text(
                    text = "Connect YouTube Music, SoundCloud or Spotify on your phone first, then scan the QR code shown on Sonovo TV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (pairState is ConnectTvState.Paired) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Column {
                        Text("TV signed in", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Sent your accounts directly to your TV over local Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Button(
                    onClick = { viewModel.reset(); onDismiss() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Done")
                }
            } else {
                Text(
                    text = "Open Sonovo on your Google TV (on the same Wi-Fi) and scan its QR code, or enter its IP, port, and 6-digit code below. This signs the TV in to ${accounts.joinToString(", ")}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = {
                        viewModel.reset()
                        qrScanner.launch(
                            QrScannerActivity.createIntent(
                                context = context,
                                title = "Scan TV QR Code",
                                subtitle = "Point your camera at the QR code on Sonovo TV",
                            ),
                        )
                    },
                    enabled = pairState !is ConnectTvState.Sending,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan TV QR code")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { incoming ->
                            // Support pasting full "ip:port" directly into the IP field.
                            if (incoming.contains(':')) {
                                val parts = incoming.split(':', limit = 2)
                                host = parts[0].filter { it.isDigit() || it == '.' }.take(15)
                                port = parts.getOrElse(1) { "" }.filter(Char::isDigit).take(5)
                            } else {
                                host = incoming.filter { it.isDigit() || it == '.' }.take(15)
                            }
                        },
                        label = { Text("TV IP") },
                        placeholder = { Text("192.168.1.20") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onNext = { portFocus.requestFocus() }),
                        modifier = Modifier.weight(1.45f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { incoming ->
                            port = incoming.filter(Char::isDigit).take(5)
                        },
                        label = { Text("Port") },
                        placeholder = { Text("45123") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onNext = { codeFocus.requestFocus() }),
                        modifier = Modifier
                            .weight(0.85f)
                            .focusRequester(portFocus),
                    )
                }

                OutlinedTextField(
                    value = code,
                    onValueChange = { incoming ->
                        val cleaned = incoming.uppercase().filter { ch ->
                            if (codeUseLetters) ch.isLetterOrDigit() || ch == '-' else ch.isDigit() || ch == '-'
                        }
                        code = cleaned.take(7)
                    },
                    label = { Text(if (codeUseLetters) "6-character code" else "6-digit code") },
                    placeholder = { Text(if (codeUseLetters) "ABC-123" else "482-910") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (codeUseLetters) KeyboardType.Ascii else KeyboardType.Number,
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (pairState !is ConnectTvState.Sending && host.isNotBlank() && port.isNotBlank() && code.isNotBlank()) {
                                viewModel.pairManual(host, port, code)
                            }
                        },
                    ),
                    trailingIcon = {
                        FilledTonalButton(
                            onClick = { codeUseLetters = !codeUseLetters },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .height(32.dp),
                        ) {
                            Text(
                                text = if (codeUseLetters) "123" else "ABC",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(codeFocus),
                )

                OutlinedButton(
                    onClick = { viewModel.pairManual(host, port, code) },
                    enabled = pairState !is ConnectTvState.Sending && host.isNotBlank() && port.isNotBlank() && code.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (pairState is ConnectTvState.Sending) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Connecting to TV…")
                    } else {
                        Text("Send sign-in to TV")
                    }
                }

                (pairState as? ConnectTvState.Error)?.let { err ->
                    Text(
                        text = err.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
