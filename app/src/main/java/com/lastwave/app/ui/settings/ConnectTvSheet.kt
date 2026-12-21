package com.lastwave.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.lastwave.app.data.tvpair.TvPairingClient
import com.lastwave.app.data.tvpair.TvPairingPayload
import com.lastwave.app.data.tvpair.TvPairingProtocol
import com.lastwave.app.data.ytmusic.YtMusicAuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val pairingClient: TvPairingClient,
) : ViewModel() {
    val ytConnection = authManager.connection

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

    fun pairManual(addressInput: String, codeInput: String) {
        val trimmed = addressInput.trim()
        val host = trimmed.substringBefore(":").trim()
        val port = trimmed.substringAfter(":", "").trim().toIntOrNull()
        if (port == null) {
            _state.value = ConnectTvState.Error("Enter the TV address shown on screen (e.g. 192.168.1.20:45123).")
            return
        }
        sendToTv(host, port, codeInput, token = "")
    }

    private fun sendToTv(host: String, port: Int, code: String, token: String) {
        val account = authManager.connection.value
        val cookieHeader = authManager.cookieHeaderValue(account)
        if (!account.isConnected || cookieHeader.isNullOrBlank()) {
            _state.value = ConnectTvState.Error("Connect YouTube Music on this phone first.")
            return
        }
        _state.value = ConnectTvState.Sending
        viewModelScope.launch {
            val result = pairingClient.sendPairing(
                host = host,
                port = port,
                code = code,
                token = token,
                payload = TvPairingPayload(
                    cookieHeader = cookieHeader,
                    accountName = account.accountName,
                    channelHandle = account.channelHandle,
                    photoUrl = account.photoUrl,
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
    val ytConnection by viewModel.ytConnection.collectAsStateWithLifecycle()
    val pairState by viewModel.state.collectAsStateWithLifecycle()
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    val qrScanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            viewModel.pairFromQr(contents)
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

            if (!ytConnection.isConnected) {
                Text(
                    text = "Connect YouTube Music on your phone first, then scan the QR code shown on Sonovo TV to sign in over local Wi-Fi.",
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
                            "Sent your session directly to your TV over local Wi-Fi.",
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
                    text = "Open Sonovo on your Google TV (on the same Wi-Fi) and scan its QR code, or enter its address and 6-character code below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = {
                        viewModel.reset()
                        qrScanner.launch(
                            ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setPrompt("Scan the QR code on Sonovo TV")
                                .setBeepEnabled(false)
                                .setOrientationLocked(false),
                        )
                    },
                    enabled = pairState !is ConnectTvState.Sending,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan TV QR code")
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("TV address (e.g. 192.168.1.20:45123)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase() },
                    label = { Text("6-character code (e.g. SNV-482)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedButton(
                    onClick = { viewModel.pairManual(address, code) },
                    enabled = pairState !is ConnectTvState.Sending && address.isNotBlank() && code.isNotBlank(),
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
